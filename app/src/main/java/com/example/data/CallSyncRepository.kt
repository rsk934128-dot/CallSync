package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AudioQuality
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.UserConfig
import com.example.model.WebhookLog
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CallSyncRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("Firestore ব্যবহারের আগে Google দিয়ে সাইন ইন করুন।")

  fun observeUserConfig(userId: String): Flow<UserConfig?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val docRef = db.collection("users").document(userId)
    emitAll(
      docRef
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(
              UserConfig::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          } else {
            null
          }
        }
        .catch { error ->
          logListenerError(error, OperationType.GET, docRef.path, userId)
          throw error
        }
    )
  }

  suspend fun ensureDefaultConfig(
    userId: String,
    email: String,
    displayName: String,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val docRef = db.collection("users").document(userId)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val payload =
          mapOf(
            "userId" to uid,
            "email" to email.take(150),
            "displayName" to displayName.take(100),
            "webhookUrl" to "https://callsync-ten.vercel.app/api/call-recordings",
            "webhookAuthToken" to "",
            "autoRecordCalls" to true,
            "autoUploadToWebsite" to true,
            "audioQuality" to AudioQuality.HIGH.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveWebhookSettings(
    userId: String,
    webhookUrl: String,
    authToken: String,
    autoRecordCalls: Boolean,
    autoUploadToWebsite: Boolean,
    audioQuality: AudioQuality,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val cleanUrl = webhookUrl.trim().take(500)
      val cleanToken = authToken.trim().take(300)
      val docRef = db.collection("users").document(userId)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload =
          mapOf(
            "userId" to uid,
            "email" to (auth.currentUser?.email ?: "").take(150),
            "displayName" to (auth.currentUser?.displayName ?: "").take(100),
            "webhookUrl" to cleanUrl,
            "webhookAuthToken" to cleanToken,
            "autoRecordCalls" to autoRecordCalls,
            "autoUploadToWebsite" to autoUploadToWebsite,
            "audioQuality" to audioQuality.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      } else {
        docRef
          .update(
            mapOf(
              "webhookUrl" to cleanUrl,
              "webhookAuthToken" to cleanToken,
              "autoRecordCalls" to autoRecordCalls,
              "autoUploadToWebsite" to autoUploadToWebsite,
              "audioQuality" to audioQuality.name,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  fun observeRecordings(userId: String): Flow<List<CallRecording>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/recordings"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(
              CallRecording::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          logListenerError(error, OperationType.LIST, path, userId)
          throw error
        }
    )
  }

  suspend fun createRecordingRecord(userId: String, recording: CallRecording): Result<String> {
    var docPath = "users/$userId/recordings"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val docRef = db.collection("users").document(userId).collection("recordings").document()
      docPath = docRef.path

      val cleanPhone = recording.phoneNumber.trim().ifBlank { "অজানা নম্বর" }.take(60)
      val cleanContact = recording.contactName.trim().take(100)
      val cleanFileName = recording.fileName.trim().ifBlank { "recording.m4a" }.take(120)
      val safeDuration = recording.durationSeconds.coerceIn(0L, 86_400L)
      val safeBytes = recording.fileSizeBytes.coerceIn(0L, 524_288_000L)

      val payload =
        mapOf(
          "userId" to uid,
          "phoneNumber" to cleanPhone,
          "contactName" to cleanContact,
          "callDirection" to CallDirection.safeValueOf(recording.callDirection).name,
          "durationSeconds" to safeDuration,
          "fileSizeBytes" to safeBytes,
          "localFilePath" to recording.localFilePath.take(500),
          "fileName" to cleanFileName,
          "notes" to recording.notes.take(500),
          "uploadStatus" to UploadStatus.safeValueOf(recording.uploadStatus).name,
          "webhookEndpoint" to recording.webhookEndpoint.take(500),
          "httpResponseCode" to recording.httpResponseCode.coerceIn(0L, 599L),
          "serverResponse" to recording.serverResponse.take(500),
          "uploadedAtEpochMs" to recording.uploadedAtEpochMs.coerceAtLeast(0L),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateRecordingMetadata(
    userId: String,
    recordingId: String,
    contactName: String,
    notes: String,
  ): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .update(
          mapOf(
            "contactName" to contactName.trim().take(100),
            "notes" to notes.trim().take(500),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateRecordingUploadStatus(
    userId: String,
    recordingId: String,
    status: UploadStatus,
    endpoint: String,
    httpCode: Int,
    serverResponse: String,
    uploadedAtEpochMs: Long,
  ): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .update(
          mapOf(
            "uploadStatus" to status.name,
            "webhookEndpoint" to endpoint.trim().take(500),
            "httpResponseCode" to httpCode.toLong().coerceIn(0L, 599L),
            "serverResponse" to serverResponse.trim().take(500),
            "uploadedAtEpochMs" to uploadedAtEpochMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteRecording(userId: String, recordingId: String): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user delete blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .delete()
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  fun observeUploadLogs(userId: String): Flow<List<WebhookLog>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/upload_logs"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("upload_logs")
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(
              WebhookLog::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            .take(40)
        }
        .catch { error ->
          logListenerError(error, OperationType.LIST, path, userId)
          throw error
        }
    )
  }

  suspend fun addUploadLog(userId: String, log: WebhookLog): Result<Unit> {
    var docPath = "users/$userId/upload_logs"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val docRef = db.collection("users").document(userId).collection("upload_logs").document()
      docPath = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "recordingId" to log.recordingId.ifBlank { "TEST_PING" }.take(128),
          "fileName" to log.fileName.take(120),
          "targetUrl" to log.targetUrl.take(500),
          "httpStatus" to log.httpStatus.coerceIn(0L, 599L),
          "success" to log.success,
          "responseMessage" to log.responseMessage.take(500),
          "durationMs" to log.durationMs.coerceIn(0L, 600_000L),
          "createdAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  private fun logListenerError(
    error: Throwable,
    op: OperationType,
    path: String,
    expectedUid: String,
  ) {
    val firestoreError =
      generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    val exceptionToLog = firestoreError ?: (error as? Exception)
    if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
      handleFirestoreError(exceptionToLog, op, path)
    }
  }
}
