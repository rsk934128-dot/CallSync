package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.model.AudioQuality
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.UserConfig
import com.example.model.WebhookLog
import com.example.recording.AudioPlaybackManager
import com.example.recording.CallRecorderService
import com.example.recording.HiddenVaultStorage
import com.example.recording.LiveRecorderState
import com.example.recording.PlaybackState
import com.example.recording.RecorderStateHolder
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

class CallSyncViewModel(
  appContext: Context,
  private val repository: CallSyncRepository,
  private val webhookUploader: WebsiteWebhookUploader,
  private val prefsStore: LocalPrefsStore,
  private val currentUserId: String,
  userEmail: String,
  userDisplayName: String,
) : ViewModel() {

  private val appContext = appContext.applicationContext
  private val playbackManager = AudioPlaybackManager(viewModelScope)
  val playbackState: StateFlow<PlaybackState> = playbackManager.state
  val liveRecorderState: StateFlow<LiveRecorderState> = RecorderStateHolder.state

  private val _autoSpeakerDuringCall = MutableStateFlow(prefsStore.autoSpeakerDuringCall)
  val autoSpeakerDuringCall: StateFlow<Boolean> = _autoSpeakerDuringCall.asStateFlow()

  private val _actionMessage = MutableStateFlow<String?>(null)
  val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

  private val _uploadingIds = MutableStateFlow<Set<String>>(emptySet())
  val uploadingIds: StateFlow<Set<String>> = _uploadingIds.asStateFlow()

  private val _isTestingWebhook = MutableStateFlow(false)
  val isTestingWebhook: StateFlow<Boolean> = _isTestingWebhook.asStateFlow()

  private val _lastTestResult = MutableStateFlow<String?>(null)
  val lastTestResult: StateFlow<String?> = _lastTestResult.asStateFlow()

  private val cloudSyncMutex = Mutex()
  private val autoSyncedAttemptIds = HashSet<String>()

  val userConfigState: StateFlow<UiState<UserConfig?>> =
    repository
      .observeUserConfig(currentUserId)
      .onEach { cfg ->
        if (cfg != null) {
          prefsStore.autoRecordCalls = cfg.autoRecordCalls
          prefsStore.autoUploadToWebsite = cfg.autoUploadToWebsite
          prefsStore.webhookUrl = cfg.webhookUrl
          prefsStore.webhookAuthToken = cfg.webhookAuthToken
          prefsStore.audioQuality = AudioQuality.safeValueOf(cfg.audioQuality)
        }
      }
      .map<UserConfig?, UiState<UserConfig?>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing user config", rootError)
        emit(UiState.Error(rootError.message ?: "সেটিংস লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val recordingsState: StateFlow<UiState<List<CallRecording>>> =
    repository
      .observeRecordings(currentUserId)
      .onEach { list -> autoSyncMissingCloudChunks(list) }
      .map<List<CallRecording>, UiState<List<CallRecording>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing recordings", rootError)
        emit(UiState.Error(rootError.message ?: "রেকর্ডিং তালিকা লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val uploadLogsState: StateFlow<UiState<List<WebhookLog>>> =
    repository
      .observeUploadLogs(currentUserId)
      .map<List<WebhookLog>, UiState<List<WebhookLog>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing upload logs", rootError)
        emit(UiState.Error(rootError.message ?: "আপলোড লগ লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  init {
    viewModelScope.launch {
      repository.ensureDefaultConfig(currentUserId, userEmail, userDisplayName)
    }
  }

  private fun autoSyncMissingCloudChunks(recordings: List<CallRecording>) {
    val candidates =
      recordings.filter { rec ->
        rec.id.isNotBlank() &&
          rec.audioChunkCount == 0L &&
          rec.audioUrl.isBlank() &&
          !autoSyncedAttemptIds.contains(rec.id)
      }
    if (candidates.isEmpty()) return

    viewModelScope.launch {
      cloudSyncMutex.withLock {
        for (rec in candidates) {
          if (autoSyncedAttemptIds.contains(rec.id)) continue
          val localFile =
            HiddenVaultStorage.resolvePlayableFile(
              context = appContext,
              localFilePath = rec.localFilePath,
              recordingId = rec.id,
              fileName = rec.fileName,
            ) ?: continue
          autoSyncedAttemptIds.add(rec.id)
          repository.syncRecordingAudioChunks(
            userId = currentUserId,
            recordingId = rec.id,
            file = localFile,
          )
        }
      }
    }
  }

  fun dialNumber(context: Context, phoneNumber: String, contactName: String) {
    val cleanNumber = phoneNumber.trim()
    if (cleanNumber.isBlank()) {
      _actionMessage.value = "কল করতে একটি ফোন নম্বর লিখুন"
      return
    }
    prefsStore.savePendingDial(cleanNumber, contactName)
    val dialIntent =
      Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(cleanNumber)}")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    try {
      context.startActivity(dialIntent)
    } catch (_: Exception) {
      _actionMessage.value = "ডিভাইসের ডায়ালার চালু করা যায়নি"
    }
  }

  fun startManualRecording(context: Context, phoneNumber: String, contactName: String) {
    val label = phoneNumber.trim().ifBlank { "সরাসরি রেকর্ডিং" }
    val direction = if (phoneNumber.isNotBlank()) CallDirection.OUTGOING else CallDirection.MANUAL
    CallRecorderService.startRecording(
      context = context,
      phoneNumber = label,
      contactName = contactName.trim(),
      direction = direction,
    )
  }

  fun stopRecording(context: Context) {
    CallRecorderService.stopRecording(context)
  }

  fun togglePlay(recording: CallRecording) {
    val localFile =
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )
    if (localFile != null) {
      playbackManager.togglePlay(appContext, recording.id, localFile)
      return
    }

    if (recording.audioUrl.isNotBlank() || recording.audioChunkCount > 0L) {
      playbackManager.setLoading(recording.id)
      viewModelScope.launch {
        val result = repository.downloadCloudAudioToVault(appContext, currentUserId, recording)
        result
          .onSuccess { cachedVaultFile ->
            playbackManager.togglePlay(appContext, recording.id, cachedVaultFile)
          }
          .onFailure { err ->
            playbackManager.reportError(
              recording.id,
              err.localizedMessage ?: "ক্লাউড থেকে অডিও নামানো যায়নি",
            )
          }
      }
      return
    }

    playbackManager.togglePlay(appContext, recording.id, null)
  }

  fun seekAudio(positionMs: Int) {
    playbackManager.seekTo(positionMs)
  }

  fun uploadRecordingToWebsite(recording: CallRecording) {
    val targetUrl = prefsStore.webhookUrl.trim()
    if (recording.id.isBlank()) return

    val localFile =
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )

    viewModelScope.launch {
      _uploadingIds.update { it + recording.id }

      if (localFile == null || !localFile.exists() || localFile.length() <= 0L) {
        _uploadingIds.update { it - recording.id }
        _actionMessage.value = "এই ডিভাইসের গোপন ভল্টে অডিও ফাইল পাওয়া যায়নি"
        return@launch
      }

      if (recording.audioChunkCount == 0L) {
        val chunkRes =
          repository.syncRecordingAudioChunks(
            userId = currentUserId,
            recordingId = recording.id,
            file = localFile,
          )
        if (!WebsiteWebhookUploader.isValidHttpUrl(targetUrl)) {
          _uploadingIds.update { it - recording.id }
          _actionMessage.value =
            if (chunkRes.isSuccess) "অডিও ওয়েবসাইট ক্লাউড ভল্টে সিঙ্ক হয়েছে ✓"
            else chunkRes.exceptionOrNull()?.localizedMessage ?: "ক্লাউড সিঙ্ক ব্যর্থ হয়েছে"
          return@launch
        }
      }

      if (!WebsiteWebhookUploader.isValidHttpUrl(targetUrl)) {
        _uploadingIds.update { it - recording.id }
        _actionMessage.value = "অডিও ওয়েবসাইট ভল্টে আছে (ওয়েবহুকের জন্য 'ওয়েবসাইট সেটআপ' দেখুন)"
        return@launch
      }

      repository.updateRecordingUploadStatus(
        userId = currentUserId,
        recordingId = recording.id,
        status = UploadStatus.UPLOADING,
        endpoint = targetUrl,
        httpCode = 0,
        serverResponse = "ওয়েবসাইটে পাঠানো হচ্ছে...",
        uploadedAtEpochMs = 0L,
      )

      val outcome =
        webhookUploader.uploadRecording(
          file = localFile,
          recording = recording,
          recordingId = recording.id,
          webhookUrl = targetUrl,
          authToken = prefsStore.webhookAuthToken,
        )

      val nextStatus = if (outcome.success) UploadStatus.UPLOADED else UploadStatus.FAILED
      val uploadedAt = if (outcome.success) System.currentTimeMillis() else 0L
      repository.updateRecordingUploadStatus(
        userId = currentUserId,
        recordingId = recording.id,
        status = nextStatus,
        endpoint = targetUrl,
        httpCode = outcome.httpCode,
        serverResponse = outcome.message,
        uploadedAtEpochMs = uploadedAt,
        audioUrl = outcome.blobUrl,
      )

      repository.addUploadLog(
        currentUserId,
        WebhookLog(
          userId = currentUserId,
          recordingId = recording.id,
          fileName = recording.fileName,
          targetUrl = targetUrl,
          httpStatus = outcome.httpCode.toLong(),
          success = outcome.success,
          responseMessage = outcome.message,
          durationMs = outcome.durationMs,
        ),
      )

      _uploadingIds.update { it - recording.id }
      _actionMessage.value =
        if (outcome.success) {
          "রেকর্ডিং সফলভাবে ওয়েবসাইটে পাঠানো হয়েছে (HTTP ${outcome.httpCode})"
        } else {
          "ওয়েব ক্লাউডে আছে, তবে ওয়েবহুক ব্যর্থ: ${outcome.message}"
        }
    }
  }

  fun uploadAllPending(recordings: List<CallRecording>) {
    val pending =
      recordings.filter {
        val status = UploadStatus.safeValueOf(it.uploadStatus)
        status == UploadStatus.PENDING ||
          status == UploadStatus.FAILED ||
          (it.audioChunkCount == 0L && it.audioUrl.isBlank())
      }
    if (pending.isEmpty()) {
      _actionMessage.value = "সিঙ্ক করার মতো কোনো অপেক্ষমাণ রেকর্ডিং নেই"
      return
    }
    pending.forEach { uploadRecordingToWebsite(it) }
  }

  fun updateRecordingDetails(
    recordingId: String,
    contactName: String,
    notes: String,
    tags: List<String> = emptyList(),
  ) {
    viewModelScope.launch {
      val result =
        repository.updateRecordingMetadata(currentUserId, recordingId, contactName, notes, tags)
      _actionMessage.value =
        if (result.isSuccess) "নোট ও ট্যাগ আপডেট হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "আপডেট করা যায়নি"
    }
  }

  fun deleteRecording(recording: CallRecording) {
    if (playbackState.value.activeRecordingId == recording.id) {
      playbackManager.stop()
    }
    viewModelScope.launch {
      deleteLocalHiddenCopies(recording)
      val result = repository.deleteRecording(currentUserId, recording.id)
      _actionMessage.value =
        if (result.isSuccess) "রেকর্ডিং মুছে ফেলা হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "মুছে ফেলা যায়নি"
    }
  }

  fun batchAddTags(recordings: List<CallRecording>, tags: List<String>) {
    if (recordings.isEmpty() || tags.isEmpty()) return
    viewModelScope.launch {
      val result = repository.batchAddTagsToRecordings(currentUserId, recordings, tags)
      _actionMessage.value =
        if (result.isSuccess) "${recordings.size}টি রেকর্ডিংয়ে ট্যাগ যুক্ত হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "ব্যাচ ট্যাগ আপডেট করা যায়নি"
    }
  }

  fun batchDeleteRecordings(recordings: List<CallRecording>) {
    if (recordings.isEmpty()) return
    val deletedIdSet = recordings.map { it.id }.toSet()
    if (playbackState.value.activeRecordingId in deletedIdSet) {
      playbackManager.stop()
    }
    viewModelScope.launch {
      recordings.forEach { deleteLocalHiddenCopies(it) }
      val result = repository.batchDeleteRecordings(currentUserId, recordings.map { it.id })
      _actionMessage.value =
        if (result.isSuccess) "${recordings.size}টি রেকর্ডিং মুছে ফেলা হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "ব্যাচ ডিলিট সম্পন্ন করা যায়নি"
    }
  }

  private fun deleteLocalHiddenCopies(recording: CallRecording) {
    try {
      if (recording.localFilePath.isNotBlank()) {
        File(recording.localFilePath).delete()
      }
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )?.delete()
      HiddenVaultStorage.createCloudCacheVaultFile(appContext, recording.id, recording.fileName).delete()
    } catch (_: Exception) {}
  }

  fun saveWebhookSettings(
    webhookUrl: String,
    authToken: String,
    autoRecordCalls: Boolean,
    autoUploadToWebsite: Boolean,
    audioQuality: AudioQuality,
  ) {
    val trimmedUrl = webhookUrl.trim()
    if (trimmedUrl.isNotBlank() && !WebsiteWebhookUploader.isValidHttpUrl(trimmedUrl)) {
      _actionMessage.value = "ওয়েবসাইট URL অবশ্যই https:// বা http:// দিয়ে শুরু হতে হবে"
      return
    }
    viewModelScope.launch {
      prefsStore.webhookUrl = trimmedUrl
      prefsStore.webhookAuthToken = authToken.trim()
      prefsStore.autoRecordCalls = autoRecordCalls
      prefsStore.autoUploadToWebsite = autoUploadToWebsite
      prefsStore.audioQuality = audioQuality

      val result =
        repository.saveWebhookSettings(
          userId = currentUserId,
          webhookUrl = trimmedUrl,
          authToken = authToken.trim(),
          autoRecordCalls = autoRecordCalls,
          autoUploadToWebsite = autoUploadToWebsite,
          audioQuality = audioQuality,
        )
      _actionMessage.value =
        if (result.isSuccess) "ওয়েবসাইট ও রেকর্ডিং সেটিংস ডাটাবেসে সংরক্ষিত হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "সেটিংস সংরক্ষণ করা যায়নি"
    }
  }

  fun toggleAutoRecordQuick(enabled: Boolean) {
    val current = (userConfigState.value as? UiState.Success)?.data
    saveWebhookSettings(
      webhookUrl = current?.webhookUrl ?: prefsStore.webhookUrl,
      authToken = current?.webhookAuthToken ?: prefsStore.webhookAuthToken,
      autoRecordCalls = enabled,
      autoUploadToWebsite = current?.autoUploadToWebsite ?: prefsStore.autoUploadToWebsite,
      audioQuality = AudioQuality.safeValueOf(current?.audioQuality ?: prefsStore.audioQuality.name),
    )
  }

  fun toggleAutoSpeakerDuringCall(enabled: Boolean) {
    prefsStore.autoSpeakerDuringCall = enabled
    _autoSpeakerDuringCall.value = enabled
    _actionMessage.value =
      if (enabled) "স্পিকার অ্যাসিস্ট চালু — কল রেকর্ডে উভয় পাশের ভয়েস আরও স্পষ্ট হবে"
      else "স্পিকার অ্যাসিস্ট বন্ধ করা হয়েছে"
  }

  fun testWebhookConnection(webhookUrl: String, authToken: String) {
    viewModelScope.launch {
      _isTestingWebhook.value = true
      val outcome = webhookUploader.testConnection(webhookUrl, authToken)
      _lastTestResult.value =
        if (outcome.success) {
          "সংযোগ সফল! HTTP ${outcome.httpCode} (${outcome.durationMs} ms) — ${outcome.message}"
        } else {
          "সংযোগ ব্যর্থ: ${outcome.message}"
        }
      if (WebsiteWebhookUploader.isValidHttpUrl(webhookUrl)) {
        repository.addUploadLog(
          currentUserId,
          WebhookLog(
            userId = currentUserId,
            recordingId = "TEST_PING",
            fileName = "connection_test.json",
            targetUrl = webhookUrl.trim(),
            httpStatus = outcome.httpCode.toLong(),
            success = outcome.success,
            responseMessage = outcome.message,
            durationMs = outcome.durationMs,
          ),
        )
      }
      _isTestingWebhook.value = false
    }
  }

  fun clearMessage() {
    _actionMessage.value = null
    RecorderStateHolder.clearMessage()
  }

  override fun onCleared() {
    playbackManager.stop()
    super.onCleared()
  }

  private companion object {
    const val TAG = "CallSyncVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}
