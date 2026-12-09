package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppCheckInitializer
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.WebhookLog
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CallRecorderService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var mediaRecorder: MediaRecorder? = null
  private var meterJob: Job? = null
  private var startPrepJob: Job? = null
  private var outputFile: File? = null
  private var displayFileName: String = "call_recording.m4a"
  private var startTimeMs: Long = 0L
  private var activePhoneNumber: String = "ফোন কল"
  private var activeContactName: String = ""
  private var activeDirection: CallDirection = CallDirection.MANUAL
  private var peakAmplitude: Int = 0
  private var audioSourceUsedLabel: String = "MIC"
  private var speakerEnabledByRecorder: Boolean = false
  private var previousSpeakerState: Boolean = false
  private var fallbackProbeDone: Boolean = false

  private lateinit var prefsStore: LocalPrefsStore
  private lateinit var repository: CallSyncRepository
  private val webhookUploader = WebsiteWebhookUploader()

  override fun onCreate() {
    super.onCreate()
    AppCheckInitializer.configureAppCheck(this)
    prefsStore = LocalPrefsStore(this)
    repository = CallSyncRepository(this)
    ensureNotificationChannel()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_START -> {
        val number = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty().ifBlank { "ফোন কল" }
        val name = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
        val direction = CallDirection.safeValueOf(intent.getStringExtra(EXTRA_CALL_DIRECTION))
        startRecordingFlow(number, name, direction)
      }
      ACTION_STOP -> {
        stopAndPersistRecording()
      }
    }
    return START_NOT_STICKY
  }

  private fun startRecordingFlow(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    if (mediaRecorder != null || isSessionPendingOrActive) return

    val hasMicPermission =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasMicPermission) {
      RecorderStateHolder.onStopped("মাইক্রোফোন অনুমতি দেওয়া হয়নি")
      stopSelf()
      return
    }

    val notification = buildRecordingNotification(phoneNumber)
    val foregroundStarted =
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
          )
        } else {
          startForeground(NOTIFICATION_ID, notification)
        }
        true
      } catch (e: Exception) {
        Log.w(TAG, "Background microphone FGS blocked by OS: ${e.message}")
        false
      }

    if (!foregroundStarted) {
      postTapToRecordNotification(this, phoneNumber, contactName, direction)
      RecorderStateHolder.onStopped("ব্যাকগ্রাউন্ড মাইক্রোফোন ব্লক হয়েছে — নোটিফিকেশনে ট্যাপ করে রেকর্ড চালু করুন")
      stopSelf()
      return
    }

    isSessionPendingOrActive = true
    activePhoneNumber = phoneNumber
    activeContactName = contactName
    activeDirection = direction
    peakAmplitude = 0
    fallbackProbeDone = false

    startPrepJob?.cancel()
    startPrepJob =
      serviceScope.launch(Dispatchers.Main) {
        // After answering an incoming call, let the telephony audio HAL transition cleanly
        // from MODE_RINGTONE to MODE_IN_CALL before grabbing the audio stream.
        if (direction != CallDirection.MANUAL) {
          delay(650L)
        }
        if (!isSessionPendingOrActive || !isActive) return@launch
        beginActualCapture(phoneNumber, contactName, direction)
      }
  }

  private fun beginActualCapture(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    val (file, publicName) = HiddenVaultStorage.createHiddenRecordingFile(this)
    val quality = prefsStore.audioQuality

    if (direction != CallDirection.MANUAL && prefsStore.autoSpeakerDuringCall) {
      applySpeakerAssistIfPossible(enable = true)
    }

    val startedSource = openRecorderWithFallbackOrder(file, quality.bitRate, quality.sampleRate, skipSources = emptySet())
    if (startedSource == null) {
      restoreSpeakerAssistIfNeeded()
      file.delete()
      isSessionPendingOrActive = false
      RecorderStateHolder.onStopped("রেকর্ডার চালু করা যায়নি")
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return
    }

    outputFile = file
    displayFileName = publicName
    audioSourceUsedLabel = startedSource
    startTimeMs = System.currentTimeMillis()
    RecorderStateHolder.onStarted(phoneNumber, contactName, direction)
    launchAmplitudeMeter()
  }

  private fun openRecorderWithFallbackOrder(
    file: File,
    bitRate: Int,
    sampleRate: Int,
    skipSources: Set<String>,
  ): String? {
    val candidates =
      listOf(
        "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
        "MIC" to MediaRecorder.AudioSource.MIC,
        "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
      )
    for ((label, source) in candidates) {
      if (skipSources.contains(label)) continue
      if (tryStartMediaRecorder(file, source, bitRate, sampleRate)) {
        return label
      }
    }
    return null
  }

  private fun launchAmplitudeMeter() {
    meterJob?.cancel()
    meterJob =
      serviceScope.launch(Dispatchers.Main) {
        var zeroTicks = 0
        while (isActive && mediaRecorder != null) {
          val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
          val rawAmp =
            try {
              mediaRecorder?.maxAmplitude ?: 0
            } catch (_: Exception) {
              0
            }
          if (rawAmp > peakAmplitude) {
            peakAmplitude = rawAmp
          }
          if (rawAmp == 0) zeroTicks += 1 else zeroTicks = 0

          // If hardware muted the current audio source completely for ~2.1s, probe fallback source once.
          if (!fallbackProbeDone && zeroTicks >= 14 && peakAmplitude == 0) {
            fallbackProbeDone = true
            if (hotSwapToNextAudioSource()) {
              zeroTicks = 0
              delay(150L)
              continue
            }
          }

          val amp = (rawAmp / 32767f).coerceIn(0.06f, 1f)
          RecorderStateHolder.onTick(elapsed, amp)
          delay(150L)
        }
      }
  }

  private fun hotSwapToNextAudioSource(): Boolean {
    val currentLabel = audioSourceUsedLabel
    val oldRecorder = mediaRecorder
    val oldFile = outputFile
    mediaRecorder = null

    try {
      oldRecorder?.stop()
    } catch (_: Exception) {}
    try {
      oldRecorder?.release()
    } catch (_: Exception) {}

    val (newFile, newPublicName) = HiddenVaultStorage.createHiddenRecordingFile(this)
    val quality = prefsStore.audioQuality
    val nextSource =
      openRecorderWithFallbackOrder(
        file = newFile,
        bitRate = quality.bitRate,
        sampleRate = quality.sampleRate,
        skipSources = setOf(currentLabel),
      )
    return if (nextSource != null) {
      oldFile?.delete()
      outputFile = newFile
      displayFileName = newPublicName
      audioSourceUsedLabel = nextSource
      Log.d(TAG, "Hot-swapped silent $currentLabel to $nextSource")
      true
    } else {
      newFile.delete()
      false
    }
  }

  private fun tryStartMediaRecorder(
    file: File,
    audioSource: Int,
    bitRate: Int,
    sampleRate: Int,
  ): Boolean {
    val recorder =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(this)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
    return try {
      recorder.setAudioSource(audioSource)
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      recorder.setAudioChannels(1)
      recorder.setAudioEncodingBitRate(bitRate)
      recorder.setAudioSamplingRate(sampleRate)
      recorder.setOutputFile(file.absolutePath)
      recorder.prepare()
      recorder.start()
      mediaRecorder = recorder
      true
    } catch (e: Exception) {
      Log.w(TAG, "MediaRecorder failed for source=$audioSource: ${e.message}")
      try {
        recorder.reset()
        recorder.release()
      } catch (_: Exception) {}
      false
    }
  }

  private fun applySpeakerAssistIfPossible(enable: Boolean) {
    try {
      val audioManager = getSystemService(AudioManager::class.java) ?: return
      if (enable) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val speaker =
            audioManager.availableCommunicationDevices.firstOrNull {
              it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
          if (speaker != null) {
            audioManager.setCommunicationDevice(speaker)
            speakerEnabledByRecorder = true
          }
        } else {
          @Suppress("DEPRECATION")
          previousSpeakerState = audioManager.isSpeakerphoneOn
          @Suppress("DEPRECATION")
          audioManager.isSpeakerphoneOn = true
          speakerEnabledByRecorder = true
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Speaker assist setup failed: ${e.message}")
    }
  }

  private fun restoreSpeakerAssistIfNeeded() {
    if (!speakerEnabledByRecorder) return
    speakerEnabledByRecorder = false
    try {
      val audioManager = getSystemService(AudioManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.clearCommunicationDevice()
      } else {
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = previousSpeakerState
      }
    } catch (_: Exception) {}
  }

  private fun stopAndPersistRecording() {
    startPrepJob?.cancel()
    startPrepJob = null
    meterJob?.cancel()
    meterJob = null
    isSessionPendingOrActive = false
    restoreSpeakerAssistIfNeeded()

    val recorder = mediaRecorder
    mediaRecorder = null

    if (recorder != null) {
      try {
        recorder.stop()
      } catch (e: Exception) {
        Log.w(TAG, "MediaRecorder stop warning: ${e.message}")
      }
      try {
        recorder.release()
      } catch (_: Exception) {}
    }

    val recordedFile = outputFile
    val exportedName = displayFileName
    outputFile = null
    val capturedStartMs = startTimeMs
    val durationSec =
      if (capturedStartMs > 0L) ((System.currentTimeMillis() - capturedStartMs) / 1000L).coerceAtLeast(1L)
      else 0L

    if (recordedFile == null || !recordedFile.exists() || recordedFile.length() <= 0L) {
      RecorderStateHolder.onStopped(null)
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return
    }

    val fileSize = recordedFile.length()
    val initialPhone = activePhoneNumber
    val initialContact = activeContactName
    val initialDirection = activeDirection
    val autoUpload = prefsStore.autoUploadToWebsite
    val targetUrl = prefsStore.webhookUrl.trim()
    val authToken = prefsStore.webhookAuthToken.trim()
    val lowSignalDuringCall = initialDirection != CallDirection.MANUAL && peakAmplitude < 200

    val initialInfo =
      if (lowSignalDuringCall) {
        "অডিও সিগন্যাল খুব কম (Android 10+ নিরাপত্তা নীতিতে কলের অপর পাশের ভয়েস ব্লক হতে পারে — কল চলাকালে স্পিকার/স্পিকার-অ্যাসিস্ট চালু রাখুন)"
      } else {
        "গোপন ফোন ভল্টে সংরক্ষিত ✓ ($audioSourceUsedLabel)"
      }

    RecorderStateHolder.onStopped(
      if (lowSignalDuringCall) {
        "গোপন ভল্টে সেভ হয়েছে (${durationSec}s), তবে সিগন্যাল কম ছিল — স্পষ্ট কলের জন্য 'স্পিকার অ্যাসিস্ট' চালু করুন"
      } else {
        "গোপন ফোন ভল্টে সেভ ও ক্লাউড সিঙ্ক শুরু হয়েছে (${durationSec}s)"
      }
    )

    serviceScope.launch {
      try {
        // Give Android's telephony provider ~800ms to flush the ended call into CallLog.Calls
        val resolvedCall =
          if (initialDirection != CallDirection.MANUAL &&
            (CallDetailsResolver.isGenericNumber(initialPhone) || initialContact.isBlank())
          ) {
            delay(800L)
            CallDetailsResolver.enrichFromCallLog(
              context = this@CallRecorderService,
              currentPhone = initialPhone,
              currentContact = initialContact,
              currentDirection = initialDirection,
              callStartEpochMs = capturedStartMs,
            )
          } else {
            val contactLookup =
              if (initialContact.isBlank()) CallDetailsResolver.resolveContactName(this@CallRecorderService, initialPhone)
              else initialContact
            ResolvedCallDetails(initialPhone, contactLookup, initialDirection)
          }

        val uid = Firebase.auth.currentUser?.uid
        if (uid != null) {
          val initialStatus =
            if (autoUpload && WebsiteWebhookUploader.isValidHttpUrl(targetUrl)) {
              UploadStatus.UPLOADING
            } else {
              UploadStatus.PENDING
            }
          val record =
            CallRecording(
              userId = uid,
              phoneNumber = resolvedCall.phoneNumber,
              contactName = resolvedCall.contactName,
              callDirection = resolvedCall.direction.name,
              durationSeconds = durationSec,
              fileSizeBytes = fileSize,
              localFilePath = recordedFile.absolutePath,
              fileName = exportedName,
              notes = "",
              uploadStatus = initialStatus.name,
              webhookEndpoint = targetUrl,
              httpResponseCode = 0L,
              serverResponse = initialInfo,
              uploadedAtEpochMs = 0L,
              deviceId = DeviceIdentityManager.getDeviceId(this@CallRecorderService),
              deviceName = DeviceIdentityManager.getDeviceName(this@CallRecorderService),
            )
          val createResult = repository.createRecordingRecord(uid, record)
          val recordingId = createResult.getOrNull()

          if (recordingId != null) {
            val chunkRes =
              repository.syncRecordingAudioChunks(
                userId = uid,
                recordingId = recordingId,
                file = recordedFile,
              )
            if (chunkRes.isFailure) {
              Log.w(TAG, "Chunk upload failed; will retry automatically: ${chunkRes.exceptionOrNull()?.message}")
            }
          }

          if (recordingId != null && initialStatus == UploadStatus.UPLOADING) {
            val outcome =
              webhookUploader.uploadRecording(
                file = recordedFile,
                recording = record,
                recordingId = recordingId,
                webhookUrl = targetUrl,
                authToken = authToken,
              )
            val finalStatus =
              if (outcome.success) UploadStatus.UPLOADED else UploadStatus.FAILED
            val uploadedAt = if (outcome.success) System.currentTimeMillis() else 0L
            repository.updateRecordingUploadStatus(
              userId = uid,
              recordingId = recordingId,
              status = finalStatus,
              endpoint = targetUrl,
              httpCode = outcome.httpCode,
              serverResponse = outcome.message,
              uploadedAtEpochMs = uploadedAt,
              audioUrl = outcome.blobUrl,
            )
            repository.addUploadLog(
              uid,
              WebhookLog(
                userId = uid,
                recordingId = recordingId,
                fileName = exportedName,
                targetUrl = targetUrl,
                httpStatus = outcome.httpCode.toLong(),
                success = outcome.success,
                responseMessage = outcome.message,
                durationMs = outcome.durationMs,
              ),
            )
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed saving or uploading recording", e)
      } finally {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
    }
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildRecordingNotification(phoneNumber: String): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, CallRecorderService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle(getString(R.string.notification_recording_title))
      .setContentText("$phoneNumber • ${getString(R.string.notification_recording_text)}")
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(android.R.drawable.ic_media_pause, "থামান", stopIntent)
      .build()
  }

  override fun onDestroy() {
    startPrepJob?.cancel()
    meterJob?.cancel()
    isSessionPendingOrActive = false
    restoreSpeakerAssistIfNeeded()
    try {
      mediaRecorder?.release()
    } catch (_: Exception) {}
    mediaRecorder = null
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "CallRecorderService"
    private const val CHANNEL_ID = "callsync_recording_channel"
    private const val NOTIFICATION_ID = 4012

    @Volatile private var isSessionPendingOrActive: Boolean = false

    const val ACTION_START = "com.example.recording.ACTION_START"
    const val ACTION_STOP = "com.example.recording.ACTION_STOP"
    const val EXTRA_PHONE_NUMBER = "extra_phone_number"
    const val EXTRA_CONTACT_NAME = "extra_contact_name"
    const val EXTRA_CALL_DIRECTION = "extra_call_direction"
    const val EXTRA_AUTO_START_FROM_NOTIF = "extra_auto_start_from_notif"
    private const val TAP_PROMPT_NOTIFICATION_ID = 4013

    fun startRecording(
      context: Context,
      phoneNumber: String,
      contactName: String = "",
      direction: CallDirection = CallDirection.MANUAL,
    ) {
      val appCtx = context.applicationContext
      val intent =
        Intent(appCtx, CallRecorderService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_PHONE_NUMBER, phoneNumber)
          putExtra(EXTRA_CONTACT_NAME, contactName)
          putExtra(EXTRA_CALL_DIRECTION, direction.name)
        }
      try {
        ContextCompat.startForegroundService(appCtx, intent)
      } catch (e: Exception) {
        Log.w(TAG, "startForegroundService failed from background: ${e.message}")
        postTapToRecordNotification(appCtx, phoneNumber, contactName, direction)
      }
    }

    fun stopRecording(context: Context) {
      val appCtx = context.applicationContext
      val manager = appCtx.getSystemService(NotificationManager::class.java)
      manager?.cancel(TAP_PROMPT_NOTIFICATION_ID)
      if (!isSessionPendingOrActive && !RecorderStateHolder.state.value.activeRecording) return
      val intent =
        Intent(appCtx, CallRecorderService::class.java).apply {
          action = ACTION_STOP
        }
      try {
        appCtx.startService(intent)
      } catch (e: Exception) {
        Log.w(TAG, "stopRecording startService skipped: ${e.message}")
      }
    }

    private fun postTapToRecordNotification(
      context: Context,
      phoneNumber: String,
      contactName: String,
      direction: CallDirection,
    ) {
      val hasPostNotif =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
      if (!hasPostNotif) return

      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
          )
        manager.createNotificationChannel(channel)
      }

      val tapIntent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
          putExtra(EXTRA_AUTO_START_FROM_NOTIF, true)
          putExtra(EXTRA_PHONE_NUMBER, phoneNumber)
          putExtra(EXTRA_CONTACT_NAME, contactName)
          putExtra(EXTRA_CALL_DIRECTION, direction.name)
        }
      val pendingIntent =
        PendingIntent.getActivity(
          context,
          4013,
          tapIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(android.R.drawable.ic_btn_speak_now)
          .setContentTitle(context.getString(R.string.notification_tap_record_title))
          .setContentText("$phoneNumber • ${context.getString(R.string.notification_tap_record_text)}")
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setAutoCancel(true)
          .setContentIntent(pendingIntent)
          .build()

      manager.notify(TAP_PROMPT_NOTIFICATION_ID, notification)
    }
  }
}
