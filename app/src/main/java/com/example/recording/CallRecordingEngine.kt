package com.example.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared recording engine that captures call audio via AudioRecord + Adaptive Voice AGC +
 * AAC MediaCodec/MediaMuxer (with automatic MediaRecorder fallback), probes non-silenced
 * AudioSources, enforces Speaker Assist across Telecom route resets, and syncs to Firestore.
 */
class CallRecordingEngine(
  rawContext: Context,
  private val onSessionFinished: () -> Unit = {},
) {
  private val context = rawContext.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val prefsStore by lazy { LocalPrefsStore(context) }
  private val repository by lazy {
    AppCheckInitializer.configureAppCheck(context)
    CallSyncRepository(context)
  }
  private val webhookUploader by lazy { WebsiteWebhookUploader() }
  private val callbackExecutor = Executors.newSingleThreadExecutor()

  private var prepJob: Job? = null
  private var captureJob: Job? = null
  private var speakerReinforceJob: Job? = null
  private var meterJob: Job? = null
  private var mediaRecorder: MediaRecorder? = null

  @Volatile private var keepCapturing: Boolean = false
  @Volatile private var sessionActive: Boolean = false
  @Volatile private var outputFile: File? = null
  @Volatile private var displayFileName: String = "call_recording.m4a"
  @Volatile private var startTimeMs: Long = 0L
  @Volatile private var activePhoneNumber: String = "ফোন কল"
  @Volatile private var activeContactName: String = ""
  @Volatile private var activeDirection: CallDirection = CallDirection.MANUAL
  @Volatile private var peakAmplitude: Int = 0
  @Volatile private var latestFrameAmplitude: Int = 0
  @Volatile private var audioSourceUsedLabel: String = "CAMCORDER"
  @Volatile private var anySourceSilencedByOs: Boolean = false
  @Volatile private var speakerEnabledByRecorder: Boolean = false
  @Volatile private var previousSpeakerState: Boolean = false

  val isActiveOrPending: Boolean
    get() = sessionActive

  fun startSession(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    if (sessionActive) return

    val hasMic =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      RecorderStateHolder.onStopped("মাইক্রোফোন অনুমতি দেওয়া হয়নি")
      onSessionFinished()
      return
    }

    sessionActive = true
    activePhoneNumber = phoneNumber
    activeContactName = contactName
    activeDirection = direction
    peakAmplitude = 0
    latestFrameAmplitude = 0
    anySourceSilencedByOs = false

    prepJob?.cancel()
    prepJob =
      scope.launch(Dispatchers.Main) {
        if (direction != CallDirection.MANUAL) {
          delay(650L)
        }
        if (!sessionActive || !isActive) return@launch
        beginCapture(phoneNumber, contactName, direction)
      }
  }

  private fun beginCapture(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    val (file, publicName) = HiddenVaultStorage.createHiddenRecordingFile(context)
    outputFile = file
    displayFileName = publicName
    startTimeMs = System.currentTimeMillis()
    keepCapturing = true

    if (direction != CallDirection.MANUAL && prefsStore.autoSpeakerDuringCall) {
      applySpeakerAssistIfPossible(enable = true)
      // Re-apply after Telecom InCallUI finishes setting initial earpiece audio route
      speakerReinforceJob?.cancel()
      speakerReinforceJob =
        scope.launch(Dispatchers.Main) {
          delay(1_100L)
          if (sessionActive && keepCapturing && prefsStore.autoSpeakerDuringCall) {
            applySpeakerAssistIfPossible(enable = true)
          }
          delay(1_500L)
          if (sessionActive && keepCapturing && prefsStore.autoSpeakerDuringCall) {
            applySpeakerAssistIfPossible(enable = true)
          }
        }
    }

    RecorderStateHolder.onStarted(phoneNumber, contactName, direction)

    captureJob?.cancel()
    captureJob =
      scope.launch(Dispatchers.IO) {
        val pcmOk = runAudioRecordCaptureWithProbing(file, direction)
        if (!pcmOk && keepCapturing && sessionActive) {
          Log.w(TAG, "AudioRecord pipeline unavailable; falling back to MediaRecorder")
          runMediaRecorderFallback(file, direction)
        }
      }
  }

  private fun buildCandidateSources(direction: CallDirection): List<Pair<String, Int>> =
    if (direction == CallDirection.MANUAL) {
      listOf(
        "MIC" to MediaRecorder.AudioSource.MIC,
        "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
        "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
      )
    } else {
      buildList {
        // CAMCORDER disables telephony AEC so loudspeaker voices are captured clearly
        add("CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER)
        add("MIC" to MediaRecorder.AudioSource.MIC)
        // OEM / Accessibility-enabled devices sometimes allow direct VOICE_CALL uplink+downlink
        add("VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL)
        add("VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          add("UNPROCESSED" to MediaRecorder.AudioSource.UNPROCESSED)
        }
        add("DEFAULT" to MediaRecorder.AudioSource.DEFAULT)
      }
    }

  private suspend fun runAudioRecordCaptureWithProbing(
    targetFile: File,
    direction: CallDirection,
  ): Boolean {
    val quality = prefsStore.audioQuality
    val sampleRate =
      if (direction == CallDirection.MANUAL) quality.sampleRate else 16_000
    val bitRate =
      if (direction == CallDirection.MANUAL) quality.bitRate else 96_000

    val candidates = buildCandidateSources(direction)
    for ((index, candidate) in candidates.withIndex()) {
      if (!keepCapturing) return true
      val (label, audioSource) = candidate
      val hasMoreCandidates = index < candidates.lastIndex

      val outcome =
        recordWithAudioRecordAndAac(
          targetFile = targetFile,
          audioSource = audioSource,
          sourceLabel = label,
          sampleRate = sampleRate,
          bitRate = bitRate,
          abortIfSilencedEarly = hasMoreCandidates,
        )

      when (outcome) {
        CaptureAttemptOutcome.COMPLETED_WITH_AUDIO,
        CaptureAttemptOutcome.COMPLETED_EMPTY -> {
          audioSourceUsedLabel = label
          return true
        }
        CaptureAttemptOutcome.SILENCED_SWAP_NEXT -> {
          Log.w(TAG, "Source $label silenced during call; swapping to next source")
          targetFile.delete()
          continue
        }
        CaptureAttemptOutcome.INIT_FAILED -> {
          targetFile.delete()
          continue
        }
      }
    }
    return false
  }

  private enum class CaptureAttemptOutcome {
    COMPLETED_WITH_AUDIO,
    COMPLETED_EMPTY,
    SILENCED_SWAP_NEXT,
    INIT_FAILED,
  }

  @SuppressLint("MissingPermission")
  private suspend fun recordWithAudioRecordAndAac(
    targetFile: File,
    audioSource: Int,
    sourceLabel: String,
    sampleRate: Int,
    bitRate: Int,
    abortIfSilencedEarly: Boolean,
  ): CaptureAttemptOutcome {
    val minBufBytes =
      AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBufBytes <= 0) return CaptureAttemptOutcome.INIT_FAILED

    val bufferBytes = maxOf(minBufBytes * 2, 4096)
    val recorder =
      try {
        AudioRecord(
          audioSource,
          sampleRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          bufferBytes,
        )
      } catch (e: SecurityException) {
        Log.w(TAG, "SecurityException opening AudioRecord($sourceLabel): ${e.message}")
        return CaptureAttemptOutcome.INIT_FAILED
      } catch (e: Exception) {
        Log.w(TAG, "Failed creating AudioRecord($sourceLabel): ${e.message}")
        return CaptureAttemptOutcome.INIT_FAILED
      }

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
      try {
        recorder.release()
      } catch (_: Exception) {}
      return CaptureAttemptOutcome.INIT_FAILED
    }

    val silencedByOs = AtomicBoolean(false)
    val recordingCallback =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        object : AudioManager.AudioRecordingCallback() {
          override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (configs != null) {
              val mySession = recorder.audioSessionId
              val silenced =
                configs.any { cfg ->
                  cfg.clientAudioSessionId == mySession && cfg.isClientSilenced
                }
              if (silenced) {
                anySourceSilencedByOs = true
                silencedByOs.set(true)
              }
            }
          }
        }
      } else {
        null
      }

    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    var trackIndex = -1
    var swappedEarly = false
    var localPeak = 0

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recordingCallback != null) {
        recorder.registerAudioRecordingCallback(callbackExecutor, recordingCallback)
      }

      val mediaFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
      encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
      encoder.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      targetFile.parentFile?.mkdirs()
      muxer = MediaMuxer(targetFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        return CaptureAttemptOutcome.INIT_FAILED
      }
      audioSourceUsedLabel = sourceLabel

      val shortChunk = ShortArray(1024)
      val pcmBytes = ByteArray(shortChunk.size * 2)
      val bufferInfo = MediaCodec.BufferInfo()
      var totalSamples = 0L
      var agcGain = 1.6f
      val attemptStartMs = System.currentTimeMillis()
      var lastUiTickMs = 0L
      var zeroAudioFrames = 0

      while (keepCapturing) {
        val samplesRead = recorder.read(shortChunk, 0, shortChunk.size)
        if (samplesRead < 0) break
        if (samplesRead == 0) {
          delay(10L)
          continue
        }

        // Measure raw peak & apply adaptive Voice AGC so speaker/remote speech is clear
        var frameRawPeak = 0
        for (i in 0 until samplesRead) {
          val v = abs(shortChunk[i].toInt())
          if (v > frameRawPeak) frameRawPeak = v
        }
        if (frameRawPeak > localPeak) localPeak = frameRawPeak
        if (localPeak > peakAmplitude) peakAmplitude = localPeak
        latestFrameAmplitude = frameRawPeak

        if (frameRawPeak == 0) zeroAudioFrames += 1 else zeroAudioFrames = 0

        val now = System.currentTimeMillis()
        if (now - lastUiTickMs >= 150L) {
          lastUiTickMs = now
          val elapsed = ((now - startTimeMs) / 1000L).coerceAtLeast(0L)
          val boostedNorm = ((frameRawPeak * agcGain) / 32767f).coerceIn(0.06f, 1f)
          RecorderStateHolder.onTick(elapsed, boostedNorm)
        }

        // Probe cancellation: if OS explicitly silenced this source or 1.1s is strictly dead zeroes, swap!
        val elapsedAttempt = now - attemptStartMs
        if (abortIfSilencedEarly && elapsedAttempt in 350L..1_500L) {
          val osMuted = silencedByOs.get()
          val deadZeroes = elapsedAttempt >= 1_100L && localPeak == 0 && zeroAudioFrames >= 25
          if (osMuted || deadZeroes) {
            swappedEarly = true
            break
          }
        }

        // Smooth Voice AGC + soft knee limiter
        val targetGain =
          if (frameRawPeak < 85) {
            0.9f
          } else {
            (22_000f / frameRawPeak.toFloat()).coerceIn(1.2f, 8.5f)
          }
        agcGain = (agcGain * 0.85f) + (targetGain * 0.15f)

        for (i in 0 until samplesRead) {
          val scaled = shortChunk[i].toFloat() * agcGain
          val limited =
            if (abs(scaled) > 26_000f) {
              (26_000f + 6_767f * tanh(((abs(scaled) - 26_000f) / 6_767f).toDouble()).toFloat()) *
                if (scaled < 0f) -1f else 1f
            } else {
              scaled
            }
          val outSample = limited.toInt().coerceIn(-32_768, 32_767).toShort()
          pcmBytes[i * 2] = (outSample.toInt() and 0xFF).toByte()
          pcmBytes[i * 2 + 1] = ((outSample.toInt() shr 8) and 0xFF).toByte()
        }

        val inputIdx = encoder.dequeueInputBuffer(10_000L)
        if (inputIdx >= 0) {
          val inBuf: ByteBuffer? = encoder.getInputBuffer(inputIdx)
          inBuf?.clear()
          val bytesLen = samplesRead * 2
          inBuf?.put(pcmBytes, 0, bytesLen)
          val ptsUs = (totalSamples * 1_000_000L) / sampleRate
          totalSamples += samplesRead
          encoder.queueInputBuffer(inputIdx, 0, bytesLen, ptsUs, 0)
        }

        val muxResult = drainEncoder(encoder, muxer, bufferInfo, muxerStarted, trackIndex, endOfStream = false)
        muxerStarted = muxResult.first
        trackIndex = muxResult.second
      }

      if (!swappedEarly) {
        // Send EOS and drain remaining AAC packets
        val eosIdx = encoder.dequeueInputBuffer(50_000L)
        if (eosIdx >= 0) {
          val ptsUs = (totalSamples * 1_000_000L) / sampleRate
          encoder.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        val muxResult = drainEncoder(encoder, muxer, bufferInfo, muxerStarted, trackIndex, endOfStream = true)
        muxerStarted = muxResult.first
        trackIndex = muxResult.second
      }

      return when {
        swappedEarly -> CaptureAttemptOutcome.SILENCED_SWAP_NEXT
        localPeak > 0 -> CaptureAttemptOutcome.COMPLETED_WITH_AUDIO
        else -> CaptureAttemptOutcome.COMPLETED_EMPTY
      }
    } catch (e: Exception) {
      Log.w(TAG, "AudioRecord/AAC capture error for $sourceLabel: ${e.message}")
      return if (abortIfSilencedEarly) CaptureAttemptOutcome.INIT_FAILED else CaptureAttemptOutcome.COMPLETED_EMPTY
    } finally {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recordingCallback != null) {
          recorder.unregisterAudioRecordingCallback(recordingCallback)
        }
      } catch (_: Exception) {}
      try {
        recorder.stop()
      } catch (_: Exception) {}
      try {
        recorder.release()
      } catch (_: Exception) {}
      try {
        encoder?.stop()
      } catch (_: Exception) {}
      try {
        encoder?.release()
      } catch (_: Exception) {}
      try {
        if (muxerStarted) {
          muxer?.stop()
        }
      } catch (_: Exception) {}
      try {
        muxer?.release()
      } catch (_: Exception) {}
    }
  }

  private fun drainEncoder(
    encoder: MediaCodec,
    muxer: MediaMuxer,
    bufferInfo: MediaCodec.BufferInfo,
    initialStarted: Boolean,
    initialTrack: Int,
    endOfStream: Boolean,
  ): Pair<Boolean, Int> {
    var started = initialStarted
    var track = initialTrack
    var iterations = 0
    while (iterations < 120) {
      iterations += 1
      val status = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 15_000L else 0L)
      when {
        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
          if (!endOfStream) break
        }
        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          if (!started) {
            track = muxer.addTrack(encoder.outputFormat)
            muxer.start()
            started = true
          }
        }
        status >= 0 -> {
          val outBuf = encoder.getOutputBuffer(status)
          if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
            if (started && track >= 0) {
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(track, outBuf, bufferInfo)
            }
          }
          encoder.releaseOutputBuffer(status, false)
          if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            break
          }
        }
      }
    }
    return started to track
  }

  private suspend fun runMediaRecorderFallback(
    file: File,
    direction: CallDirection,
  ) {
    val quality = prefsStore.audioQuality
    val sampleRate = if (direction == CallDirection.MANUAL) quality.sampleRate else 16_000
    val bitRate = if (direction == CallDirection.MANUAL) quality.bitRate else 96_000
    val candidates = buildCandidateSources(direction)

    var startedLabel: String? = null
    for ((label, source) in candidates) {
      val rec =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          MediaRecorder(context)
        } else {
          @Suppress("DEPRECATION")
          MediaRecorder()
        }
      val ok =
        try {
          rec.setAudioSource(source)
          rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
          rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
          rec.setAudioChannels(1)
          rec.setAudioEncodingBitRate(bitRate)
          rec.setAudioSamplingRate(sampleRate)
          rec.setOutputFile(file.absolutePath)
          rec.prepare()
          rec.start()
          mediaRecorder = rec
          true
        } catch (e: Exception) {
          Log.w(TAG, "MediaRecorder fallback failed for $label: ${e.message}")
          try {
            rec.reset()
            rec.release()
          } catch (_: Exception) {}
          false
        }
      if (ok) {
        startedLabel = label
        break
      }
    }

    if (startedLabel == null) {
      keepCapturing = false
      return
    }

    audioSourceUsedLabel = "${startedLabel}_MR"
    while (keepCapturing && mediaRecorder != null) {
      val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
      val rawAmp =
        try {
          mediaRecorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
          0
        }
      if (rawAmp > peakAmplitude) peakAmplitude = rawAmp
      RecorderStateHolder.onTick(elapsed, (rawAmp / 32767f).coerceIn(0.06f, 1f))
      delay(150L)
    }
  }

  private fun applySpeakerAssistIfPossible(enable: Boolean) {
    try {
      val audioManager = context.getSystemService(AudioManager::class.java) ?: return
      if (enable) {
        var routed = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val speaker =
            audioManager.availableCommunicationDevices.firstOrNull {
              it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
          if (speaker != null) {
            routed = audioManager.setCommunicationDevice(speaker)
            if (routed) speakerEnabledByRecorder = true
          }
        }
        if (!routed) {
          @Suppress("DEPRECATION")
          if (!speakerEnabledByRecorder) {
            previousSpeakerState = audioManager.isSpeakerphoneOn
          }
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
      val audioManager = context.getSystemService(AudioManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.clearCommunicationDevice()
      }
      @Suppress("DEPRECATION")
      audioManager.isSpeakerphoneOn = previousSpeakerState
    } catch (_: Exception) {}
  }

  fun stopAndPersist() {
    if (!sessionActive && !keepCapturing && mediaRecorder == null) {
      onSessionFinished()
      return
    }
    prepJob?.cancel()
    prepJob = null
    speakerReinforceJob?.cancel()
    speakerReinforceJob = null
    meterJob?.cancel()
    meterJob = null
    keepCapturing = false
    sessionActive = false
    restoreSpeakerAssistIfNeeded()

    val legacyRec = mediaRecorder
    mediaRecorder = null
    if (legacyRec != null) {
      try {
        legacyRec.stop()
      } catch (_: Exception) {}
      try {
        legacyRec.release()
      } catch (_: Exception) {}
    }

    val recordedFile = outputFile
    val exportedName = displayFileName
    val capturedStartMs = startTimeMs
    val initialPhone = activePhoneNumber
    val initialContact = activeContactName
    val initialDirection = activeDirection

    scope.launch {
      try {
        withTimeoutOrNull(3_000L) {
          captureJob?.join()
        }
        captureJob = null
        outputFile = null

        val durationSec =
          if (capturedStartMs > 0L) ((System.currentTimeMillis() - capturedStartMs) / 1000L).coerceAtLeast(1L)
          else 0L

        if (recordedFile == null || !recordedFile.exists() || recordedFile.length() <= 0L) {
          RecorderStateHolder.onStopped(null)
          return@launch
        }

        val fileSize = recordedFile.length()
        val autoUpload = prefsStore.autoUploadToWebsite
        val targetUrl = prefsStore.webhookUrl.trim()
        val authToken = prefsStore.webhookAuthToken.trim()
        val lowSignalDuringCall = initialDirection != CallDirection.MANUAL && peakAmplitude < 120
        val accessEnabled = CallSyncCallAccessibilityService.isEnabled(context)

        val initialInfo =
          when {
            (anySourceSilencedByOs || lowSignalDuringCall) && !accessEnabled ->
              "Android অডিও সুরক্ষায় ভয়েস সীমিত হয়েছে — স্পষ্ট রেকর্ডের জন্য হোম স্ক্রিন থেকে 'কল অডিও সহায়ক (Accessibility)' চালু করুন"
            lowSignalDuringCall ->
              "অডিও সিগন্যাল কম ($audioSourceUsedLabel) — কল চলাকালে লাউডস্পিকার চালু রাখুন"
            else ->
              "গোপন ফোন ভল্টে সংরক্ষিত ✓ ($audioSourceUsedLabel + Voice AGC)"
          }

        RecorderStateHolder.onStopped(
          when {
            (anySourceSilencedByOs || lowSignalDuringCall) && !accessEnabled ->
              "অডিও ব্লক হয়েছে (${durationSec}s) — 'কল অডিও সহায়ক (Accessibility)' চালু করলে স্পষ্ট শোনা যাবে"
            lowSignalDuringCall ->
              "সেভ হয়েছে (${durationSec}s), তবে সিগন্যাল কম ছিল ($audioSourceUsedLabel)"
            else ->
              "স্পষ্ট অডিও সহ গোপন ভল্টে সেভ ও ক্লাউড সিঙ্ক শুরু হয়েছে (${durationSec}s)"
          }
        )

        val resolvedCall =
          if (initialDirection != CallDirection.MANUAL &&
            (CallDetailsResolver.isGenericNumber(initialPhone) || initialContact.isBlank())
          ) {
            delay(800L)
            CallDetailsResolver.enrichFromCallLog(
              context = context,
              currentPhone = initialPhone,
              currentContact = initialContact,
              currentDirection = initialDirection,
              callStartEpochMs = capturedStartMs,
            )
          } else {
            val contactLookup =
              if (initialContact.isBlank()) CallDetailsResolver.resolveContactName(context, initialPhone)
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
              deviceId = DeviceIdentityManager.getDeviceId(context),
              deviceName = DeviceIdentityManager.getDeviceName(context),
            )
          val createResult = repository.createRecordingRecord(uid, record)
          val recordingId = createResult.getOrNull()

          if (recordingId != null) {
            repository.syncRecordingAudioChunks(
              userId = uid,
              recordingId = recordingId,
              file = recordedFile,
            )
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
        onSessionFinished()
      }
    }
  }

  fun destroy() {
    prepJob?.cancel()
    speakerReinforceJob?.cancel()
    meterJob?.cancel()
    keepCapturing = false
    sessionActive = false
    restoreSpeakerAssistIfNeeded()
    try {
      mediaRecorder?.release()
    } catch (_: Exception) {}
    mediaRecorder = null
    scope.cancel()
    callbackExecutor.shutdownNow()
  }

  private companion object {
    const val TAG = "CallRecordingEngine"
  }
}
