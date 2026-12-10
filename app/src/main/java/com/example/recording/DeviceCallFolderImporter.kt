package com.example.recording

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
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
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class FolderImportOutcome(
  val importedCount: Int,
  val hiddenOriginalsCount: Int,
  val noMediaProtected: Boolean,
  val summaryMessage: String,
)

/**
 * Reads call & voice recordings saved by the phone's built-in Recorder / Call Recorder
 * (including `Music/Recordings` subfolders: Call Recordings, Interview Recordings,
 * Meeting Recordings, Standard Recordings) via Play-compliant Storage Access Framework
 * (`OpenDocumentTree`), converts OEM-only formats (.amr/.awb/.3gp) to browser-playable AAC (.m4a),
 * copies them into CallSync's hidden .nomedia vault + Cloud Vault, and supports hiding public files
 * plus on-demand remote sync triggered from the Website Vault.
 */
object DeviceCallFolderImporter {
  private const val TAG = "DeviceFolderImporter"
  private const val NOMEDIA_NAME = ".nomedia"
  private const val MAX_SUBFOLDER_DEPTH = 3

  private val SUPPORTED_EXTENSIONS =
    setOf("mp3", "m4a", "mp4", "amr", "aac", "wav", "3gp", "3ga", "ogg", "opus", "flac", "awb")

  private val importMutex = Mutex()
  private val remoteCommandMutex = Mutex()
  private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var pendingPostCallJob: Job? = null

  fun suggestedInitialUri(): Uri? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        DocumentsContract.buildDocumentUri(
          "com.android.externalstorage.documents",
          "primary:Music/Recordings",
        )
      } catch (_: Exception) {
        null
      }
    } else {
      null
    }

  fun extractFolderLabel(treeUri: Uri): String {
    return try {
      val docId = DocumentsContract.getTreeDocumentId(treeUri)
      val clean = docId.substringAfter(':', docId).trim().trim('/')
      clean.ifBlank { treeUri.lastPathSegment.orEmpty().substringAfter(':', "Recordings") }
    } catch (_: Exception) {
      "Device Recordings"
    }
  }

  fun persistTreePermissionAndSave(context: Context, treeUri: Uri): String {
    val ctx = context.applicationContext
    val cr = ctx.contentResolver
    val takeFlags =
      Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
      cr.takePersistableUriPermission(treeUri, takeFlags)
    } catch (_: Exception) {
      try {
        cr.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (e: Exception) {
        Log.w(TAG, "Could not persist SAF permission: ${e.message}")
      }
    }

    val label = extractFolderLabel(treeUri)
    val prefs = LocalPrefsStore(ctx)
    prefs.deviceCallFolderUri = treeUri.toString()
    prefs.deviceCallFolderLabel = label
    prefs.autoImportDeviceCallFolder = true

    if (prefs.hideDeviceCallFolderNomedia) {
      ensureNoMediaInSafFolder(ctx, treeUri)
    }
    return label
  }

  fun hasPersistedWriteGrant(context: Context, treeUri: Uri): Boolean {
    return try {
      context.contentResolver.persistedUriPermissions.any { perm ->
        perm.uri == treeUri && perm.isWritePermission
      }
    } catch (_: Exception) {
      false
    }
  }

  fun ensureNoMediaInSafFolder(context: Context, treeUri: Uri): Boolean {
    return try {
      val cr = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      var rootProtected = ensureNoMediaInSingleDocFolder(cr, treeUri, rootDocId)

      val queue = ArrayDeque<Pair<String, Int>>()
      queue.add(rootDocId to 0)
      while (queue.isNotEmpty()) {
        val (parentId, depth) = queue.removeFirst()
        if (depth >= 2) continue
        for (subDocId in listChildDirectoryIds(cr, treeUri, parentId)) {
          if (ensureNoMediaInSingleDocFolder(cr, treeUri, subDocId)) {
            rootProtected = true
          }
          queue.add(subDocId to (depth + 1))
        }
      }
      rootProtected
    } catch (e: Exception) {
      Log.w(TAG, "Could not create .nomedia in SAF folder tree: ${e.message}")
      false
    }
  }

  private fun ensureNoMediaInSingleDocFolder(
    cr: ContentResolver,
    treeUri: Uri,
    folderDocId: String,
  ): Boolean {
    return try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
      var alreadyExists = false
      cr.query(
        childrenUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val name = cursor.getString(0).orEmpty()
          if (name.equals(NOMEDIA_NAME, ignoreCase = true)) {
            alreadyExists = true
            break
          }
        }
      }
      if (alreadyExists) return true

      val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, folderDocId)
      DocumentsContract.createDocument(
        cr,
        parentDocUri,
        "application/octet-stream",
        NOMEDIA_NAME,
      ) != null
    } catch (_: Exception) {
      false
    }
  }

  fun removeNoMediaFromSafFolder(context: Context, treeUri: Uri): Boolean {
    return try {
      val cr = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      var deletedAny = removeNoMediaInSingleDocFolder(cr, treeUri, rootDocId)

      val queue = ArrayDeque<Pair<String, Int>>()
      queue.add(rootDocId to 0)
      while (queue.isNotEmpty()) {
        val (parentId, depth) = queue.removeFirst()
        if (depth >= 2) continue
        for (subDocId in listChildDirectoryIds(cr, treeUri, parentId)) {
          if (removeNoMediaInSingleDocFolder(cr, treeUri, subDocId)) {
            deletedAny = true
          }
          queue.add(subDocId to (depth + 1))
        }
      }
      deletedAny
    } catch (_: Exception) {
      false
    }
  }

  private fun removeNoMediaInSingleDocFolder(
    cr: ContentResolver,
    treeUri: Uri,
    folderDocId: String,
  ): Boolean {
    return try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
      var deleted = false
      cr.query(
        childrenUri,
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val docId = cursor.getString(0).orEmpty()
          val name = cursor.getString(1).orEmpty()
          if (name.equals(NOMEDIA_NAME, ignoreCase = true) && docId.isNotBlank()) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            if (DocumentsContract.deleteDocument(cr, docUri)) {
              deleted = true
            }
          }
        }
      }
      deleted
    } catch (_: Exception) {
      false
    }
  }

  private fun listChildDirectoryIds(
    cr: ContentResolver,
    treeUri: Uri,
    parentDocId: String,
  ): List<String> {
    val result = mutableListOf<String>()
    try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
      cr.query(
        childrenUri,
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val docId = cursor.getString(0).orEmpty()
          val name = cursor.getString(1).orEmpty()
          val mime = cursor.getString(2).orEmpty()
          if (docId.isNotBlank() &&
            !name.startsWith(".") &&
            mime == DocumentsContract.Document.MIME_TYPE_DIR
          ) {
            result += docId
          }
        }
      }
    } catch (_: Exception) {}
    return result
  }

  fun scheduleImportAfterCallEnd(context: Context) {
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    if (prefs.deviceCallFolderUri.isBlank() || !prefs.autoImportDeviceCallFolder) return

    pendingPostCallJob?.cancel()
    pendingPostCallJob =
      backgroundScope.launch {
        // Give OEM dialer (MIUI/OPPO/Realme/Samsung) time to close and flush its call recording file
        delay(3_200L)
        importNewRecordings(
          context = appCtx,
          maxFiles = 10,
          onlyModifiedWithinMs = 15 * 60_000L,
        )
      }
  }

  suspend fun publishConnectedFolderState(context: Context, statusText: String? = null) {
    val appCtx = context.applicationContext
    val uid = Firebase.auth.currentUser?.uid ?: return
    val prefs = LocalPrefsStore(appCtx)
    val label = prefs.deviceCallFolderLabel
    val repository = CallSyncRepository(appCtx)
    repository.updateRemoteSyncState(
      userId = uid,
      folderLabel = label,
      status = statusText,
    )
  }

  fun handleRemoteSyncRequestIfNeeded(context: Context, remoteNonce: Long) {
    if (remoteNonce <= 0L) return
    val appCtx = context.applicationContext
    backgroundScope.launch {
      remoteCommandMutex.withLock {
        val prefs = LocalPrefsStore(appCtx)
        if (remoteNonce <= prefs.lastHandledRemoteSyncNonce) return@withLock
        prefs.lastHandledRemoteSyncNonce = remoteNonce

        val uid = Firebase.auth.currentUser?.uid ?: return@withLock
        AppCheckInitializer.configureAppCheck(appCtx)
        val repository = CallSyncRepository(appCtx)

        if (prefs.deviceCallFolderUri.isBlank()) {
          repository.updateRemoteSyncState(
            userId = uid,
            folderLabel = "",
            status = "ফোনে এখনো Music/Recordings ফোল্ডার নির্বাচন করা হয়নি",
          )
          return@withLock
        }

        repository.updateRemoteSyncState(
          userId = uid,
          folderLabel = prefs.deviceCallFolderLabel,
          status = "ফোনের ফোল্ডার স্ক্যান ও আপলোড চলছে...",
        )

        val outcome =
          importNewRecordings(
            context = appCtx,
            maxFiles = 50,
            onlyModifiedWithinMs = null,
          )
        repository.updateRemoteSyncState(
          userId = uid,
          folderLabel = prefs.deviceCallFolderLabel,
          status = outcome.summaryMessage.take(195),
        )
      }
    }
  }

  private data class FolderVisitNode(
    val docId: String,
    val folderCategory: String,
    val depth: Int,
  )

  private data class SafAudioCandidate(
    val docId: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val folderCategory: String,
  ) {
    val signatureKey: String
      get() = "$folderCategory|$displayName|$sizeBytes|$lastModifiedMs"
  }

  suspend fun importNewRecordings(
    context: Context,
    maxFiles: Int = 50,
    onlyModifiedWithinMs: Long? = null,
  ): FolderImportOutcome =
    withContext(Dispatchers.IO) {
      importMutex.withLock {
        val appCtx = context.applicationContext
        val prefs = LocalPrefsStore(appCtx)
        val rawUri = prefs.deviceCallFolderUri
        if (rawUri.isBlank()) {
          return@withLock FolderImportOutcome(
            importedCount = 0,
            hiddenOriginalsCount = 0,
            noMediaProtected = false,
            summaryMessage = "কোনো ডিভাইস রেকর্ডিং ফোল্ডার নির্বাচন করা হয়নি",
          )
        }

        val treeUri =
          try {
            Uri.parse(rawUri)
          } catch (_: Exception) {
            return@withLock FolderImportOutcome(
              importedCount = 0,
              hiddenOriginalsCount = 0,
              noMediaProtected = false,
              summaryMessage = "নির্বাচিত ফোল্ডারের পাথ সঠিক নয় — পুনরায় নির্বাচন করুন",
            )
          }

        val noMediaOk =
          if (prefs.hideDeviceCallFolderNomedia) {
            ensureNoMediaInSafFolder(appCtx, treeUri)
          } else {
            false
          }

        val rootShortLabel =
          prefs.deviceCallFolderLabel
            .trim('/')
            .substringAfterLast('/', prefs.deviceCallFolderLabel)
            .ifBlank { "Recordings" }

        val allAudioFiles = queryAudioCandidates(appCtx.contentResolver, treeUri, rootShortLabel)
        val unimported =
          allAudioFiles
            .asSequence()
            .filter { item ->
              onlyModifiedWithinMs == null ||
                (System.currentTimeMillis() - item.lastModifiedMs) <= onlyModifiedWithinMs
            }
            .filter { !prefs.isDeviceFileImported(it.signatureKey) }
            .sortedByDescending { it.lastModifiedMs }
            .toList()

        val candidates = unimported.take(maxFiles)
        val remainingCount = (unimported.size - candidates.size).coerceAtLeast(0)

        if (candidates.isEmpty()) {
          val msg =
            if (allAudioFiles.isNotEmpty()) {
              "সকল ফোল্ডারের ${allAudioFiles.size}টি রেকর্ডিং ইতিমধ্যে ক্লাউড ভল্টে সিঙ্ক করা আছে ✓"
            } else {
              "নির্বাচিত ফোল্ডার ও সাব-ফোল্ডারে কোনো অডিও ফাইল পাওয়া যায়নি"
            }
          return@withLock FolderImportOutcome(
            importedCount = 0,
            hiddenOriginalsCount = 0,
            noMediaProtected = noMediaOk,
            summaryMessage = msg,
          )
        }

        AppCheckInitializer.configureAppCheck(appCtx)
        val repository = CallSyncRepository(appCtx)
        val webhookUploader = WebsiteWebhookUploader()
        val uid = Firebase.auth.currentUser?.uid
        val canDeleteOriginals =
          prefs.moveAndHideImportedFiles && hasPersistedWriteGrant(appCtx, treeUri)
        val autoUpload = prefs.autoUploadToWebsite
        val targetUrl = prefs.webhookUrl.trim()
        val authToken = prefs.webhookAuthToken.trim()

        var importedCount = 0
        var hiddenOriginalsCount = 0

        for (candidate in candidates) {
          val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, candidate.docId)
          val ext = candidate.displayName.substringAfterLast('.', "m4a").lowercase(Locale.US)
          val (rawVaultFile, rawDisplayFileName) =
            HiddenVaultStorage.createHiddenImportedFile(
              context = appCtx,
              originalExtension = ext,
              timestampMs = candidate.lastModifiedMs,
            )

          val copied = copyUriToFile(appCtx.contentResolver, docUri, rawVaultFile)
          if (!copied || !rawVaultFile.exists() || rawVaultFile.length() <= 0L) {
            rawVaultFile.delete()
            continue
          }

          val compatTarget =
            HiddenVaultStorage.createHiddenImportedFile(
              context = appCtx,
              originalExtension = "m4a",
              timestampMs = candidate.lastModifiedMs,
            ).first
          val compatResult =
            AudioWebCompatConverter.ensureBrowserPlayableFile(
              sourceFile = rawVaultFile,
              originalExtension = ext,
              rawMime = candidate.mimeType,
              transcodedOutputFile = compatTarget,
            )
          val finalVaultFile = compatResult.file
          val finalDisplayFileName =
            if (compatResult.transcodedForWeb) {
              rawDisplayFileName.substringBeforeLast('.') + ".m4a"
            } else {
              rawDisplayFileName
            }
          val finalMimeType = compatResult.mimeType

          val durationSec = extractDurationSeconds(finalVaultFile)
          val parsed = parsePhoneAndContactFromFilename(candidate.displayName)
          val folderCategory = candidate.folderCategory.trim().take(32)
          val folderLower = folderCategory.lowercase(Locale.US)
          val isNonCallFolder =
            folderLower.contains("interview") ||
              folderLower.contains("meeting") ||
              folderLower.contains("standard") ||
              folderLower.contains("voice") ||
              folderLower.contains("memo")

          val finalPhone: String
          val finalContact: String
          val finalDirection: CallDirection

          if (isNonCallFolder) {
            finalDirection = CallDirection.MANUAL
            finalPhone = folderCategory.ifBlank { "ভয়েস রেকর্ডিং" }.take(60)
            finalContact =
              cleanTitleFromFilename(candidate.displayName)
                .ifBlank { parsed.second.ifBlank { candidate.displayName.substringBeforeLast('.') } }
                .take(100)
          } else {
            val resolved =
              CallDetailsResolver.enrichFromCallLog(
                context = appCtx,
                currentPhone = parsed.first.ifBlank { folderCategory.ifBlank { "সিস্টেম কল" } },
                currentContact = parsed.second,
                currentDirection = CallDirection.INCOMING,
                callStartEpochMs = candidate.lastModifiedMs,
              )
            finalPhone = resolved.phoneNumber
            finalContact = resolved.contactName
            finalDirection = resolved.direction
          }

          val tags =
            if (folderCategory.isNotBlank()) listOf(folderCategory) else emptyList()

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
                phoneNumber = finalPhone,
                contactName = finalContact,
                callDirection = finalDirection.name,
                durationSeconds = durationSec,
                fileSizeBytes = finalVaultFile.length(),
                localFilePath = finalVaultFile.absolutePath,
                fileName = finalDisplayFileName,
                notes =
                  "${folderCategory.ifBlank { "সিস্টেম ফোল্ডার" }} থেকে সংগৃহীত (${candidate.displayName})",
                tags = tags,
                uploadStatus = initialStatus.name,
                webhookEndpoint = targetUrl,
                httpResponseCode = 0L,
                serverResponse = "ডিভাইস রেকর্ডিং থেকে গোপন ভল্টে ও ওয়েবসাইটে সিঙ্কড ✓",
                uploadedAtEpochMs = 0L,
                audioMimeType = finalMimeType,
                deviceId = DeviceIdentityManager.getDeviceId(appCtx),
                deviceName = DeviceIdentityManager.getDeviceName(appCtx),
              )
            val createRes = repository.createRecordingRecord(uid, record)
            val recordingId = createRes.getOrNull()
            if (recordingId != null) {
              repository.syncRecordingAudioChunks(
                userId = uid,
                recordingId = recordingId,
                file = finalVaultFile,
                mimeType = finalMimeType,
              )
              if (initialStatus == UploadStatus.UPLOADING) {
                val outcome =
                  webhookUploader.uploadRecording(
                    file = finalVaultFile,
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
                    fileName = finalDisplayFileName,
                    targetUrl = targetUrl,
                    httpStatus = outcome.httpCode.toLong(),
                    success = outcome.success,
                    responseMessage = outcome.message,
                    durationMs = outcome.durationMs,
                  ),
                )
              }
            }
          }

          prefs.markDeviceFileImported(candidate.signatureKey)
          importedCount += 1

          if (canDeleteOriginals) {
            try {
              if (DocumentsContract.deleteDocument(appCtx.contentResolver, docUri)) {
                hiddenOriginalsCount += 1
              }
            } catch (e: Exception) {
              Log.w(TAG, "Could not remove original SAF file ${candidate.displayName}: ${e.message}")
            }
          }
        }

        val remainingNote =
          if (remainingCount > 0) " (আরও ${remainingCount}টি বাকি আছে — আবার সিঙ্ক চাপুন)" else ""
        val summary =
          when {
            importedCount > 0 && hiddenOriginalsCount > 0 ->
              "${importedCount}টি রেকর্ডিং ওয়েবসাইটে সিঙ্ক হয়েছে ও পাবলিক ফাইল লুকানো হয়েছে ✓$remainingNote"
            importedCount > 0 ->
              "${importedCount}টি রেকর্ডিং গোপন ভল্ট ও ওয়েবসাইটে সিঙ্ক হয়েছে ✓$remainingNote"
            else ->
              "নতুন রেকর্ডিং ইম্পোর্ট করা যায়নি — ফোল্ডার অনুমতি যাচাই করুন"
          }

        if (uid != null) {
          repository.updateRemoteSyncState(
            userId = uid,
            folderLabel = prefs.deviceCallFolderLabel,
            status = summary,
          )
        }

        FolderImportOutcome(
          importedCount = importedCount,
          hiddenOriginalsCount = hiddenOriginalsCount,
          noMediaProtected = noMediaOk,
          summaryMessage = summary,
        )
      }
    }

  private fun queryAudioCandidates(
    cr: ContentResolver,
    treeUri: Uri,
    rootLabel: String,
  ): List<SafAudioCandidate> {
    val result = mutableListOf<SafAudioCandidate>()
    val visitedFolders = HashSet<String>()
    val queue = ArrayDeque<FolderVisitNode>()

    try {
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      queue.add(FolderVisitNode(docId = rootDocId, folderCategory = rootLabel, depth = 0))
      visitedFolders.add(rootDocId)

      val projection =
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
          DocumentsContract.Document.COLUMN_SIZE,
          DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

      while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val childrenUri =
          DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.docId)
        try {
          cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
              val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
              val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
              val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
              val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
              val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

              if (docId.isBlank() || name.isBlank()) continue
              if (name.startsWith(".")) continue

              if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                if (current.depth < MAX_SUBFOLDER_DEPTH && visitedFolders.add(docId)) {
                  queue.add(
                    FolderVisitNode(
                      docId = docId,
                      folderCategory = name.trim().ifBlank { current.folderCategory },
                      depth = current.depth + 1,
                    )
                  )
                }
                continue
              }

              if (size <= 256L) continue

              val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
              val isAudio =
                SUPPORTED_EXTENSIONS.contains(ext) ||
                  mime.startsWith("audio/") ||
                  mime == "video/3gpp" ||
                  mime == "application/ogg"
              if (!isAudio) continue

              result +=
                SafAudioCandidate(
                  docId = docId,
                  displayName = name,
                  mimeType = mime,
                  sizeBytes = size,
                  lastModifiedMs = modified,
                  folderCategory = current.folderCategory,
                )
            }
          }
        } catch (inner: Exception) {
          Log.w(TAG, "Error querying SAF subfolder ${current.folderCategory}: ${inner.message}")
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error querying SAF folder tree: ${e.message}")
    }
    return result
  }

  private fun copyUriToFile(
    cr: ContentResolver,
    docUri: Uri,
    destFile: File,
  ): Boolean {
    return try {
      destFile.parentFile?.mkdirs()
      cr.openInputStream(docUri)?.use { input ->
        FileOutputStream(destFile).use { output ->
          val buffer = ByteArray(16_384)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
          }
          output.flush()
        }
      } ?: return false
      true
    } catch (e: Exception) {
      Log.w(TAG, "Copy SAF file failed: ${e.message}")
      false
    }
  }

  private fun extractDurationSeconds(file: File): Long {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val ms =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      (ms / 1000L).coerceAtLeast(1L)
    } catch (_: Exception) {
      1L
    } finally {
      try {
        retriever.release()
      } catch (_: Exception) {}
    }
  }

  private fun cleanTitleFromFilename(fileName: String): String {
    return fileName
      .substringBeforeLast('.')
      .replace('_', ' ')
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private fun parsePhoneAndContactFromFilename(fileName: String): Pair<String, String> {
    val base = fileName.substringBeforeLast('.')
    val phoneRegex = Regex("(\\+?\\d[\\d\\s-]{5,14}\\d)")
    val phoneMatch = phoneRegex.find(base)?.value?.replace(Regex("[\\s-]"), "") ?: ""
    val parenName =
      Regex("\\(([^()0-9+][^()]{1,40})\\)").find(base)?.groupValues?.getOrNull(1)?.trim() ?: ""
    val atName =
      Regex("Call@([^(@_]+)").find(base)?.groupValues?.getOrNull(1)?.trim() ?: ""
    val contact = parenName.ifBlank { atName }
    return phoneMatch to contact
  }
}
