package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.recording.PlaybackState
import com.example.ui.UiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class RecordingFilter(val labelBn: String) {
  ALL("সবগুলো"),
  UPLOADED("ওয়েবসাইটে গেছে"),
  PENDING("অপেক্ষমাণ"),
  FAILED("ব্যর্থ"),
}

@Composable
fun RecordingsLibraryScreen(
  recordingsState: UiState<List<CallRecording>>,
  playbackState: PlaybackState,
  uploadingIds: Set<String>,
  onTogglePlay: (CallRecording) -> Unit,
  onSeekAudio: (Int) -> Unit,
  onUploadOne: (CallRecording) -> Unit,
  onUploadAllPending: (List<CallRecording>) -> Unit,
  onEditDetails: (recordingId: String, contactName: String, notes: String) -> Unit,
  onDeleteRecording: (CallRecording) -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(RecordingFilter.ALL) }
  var editingTarget by remember { mutableStateOf<CallRecording?>(null) }
  var deletingTarget by remember { mutableStateOf<CallRecording?>(null) }

  when (recordingsState) {
    is UiState.Loading -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = EmeraldPrimary)
      }
    }
    is UiState.Error -> {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.medium,
        ) {
          Text(
            text = recordingsState.message,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    }
    is UiState.Success -> {
      val allRecordings = recordingsState.data
      val filtered =
        remember(allRecordings, searchQuery, selectedFilter) {
          allRecordings.filter { item ->
            val status = UploadStatus.safeValueOf(item.uploadStatus)
            val matchesFilter =
              when (selectedFilter) {
                RecordingFilter.ALL -> true
                RecordingFilter.UPLOADED -> status == UploadStatus.UPLOADED
                RecordingFilter.PENDING ->
                  status == UploadStatus.PENDING || status == UploadStatus.UPLOADING
                RecordingFilter.FAILED -> status == UploadStatus.FAILED
              }
            val q = searchQuery.trim().lowercase()
            val matchesSearch =
              q.isEmpty() ||
                item.phoneNumber.lowercase().contains(q) ||
                item.contactName.lowercase().contains(q) ||
                item.notes.lowercase().contains(q) ||
                item.fileName.lowercase().contains(q)
            matchesFilter && matchesSearch
          }
        }

      val pendingCount =
        remember(allRecordings) {
          allRecordings.count {
            val st = UploadStatus.safeValueOf(it.uploadStatus)
            st == UploadStatus.PENDING || st == UploadStatus.FAILED
          }
        }

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("নম্বর, নাম বা ফাইল খুঁজুন...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("recordings_search_input"),
            shape = MaterialTheme.shapes.medium,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LazyRow(
              modifier = Modifier.weight(1f),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(RecordingFilter.entries) { filter ->
                FilterChip(
                  selected = selectedFilter == filter,
                  onClick = { selectedFilter = filter },
                  label = { Text(filter.labelBn) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = EmeraldContainer,
                      selectedLabelColor = EmeraldBright,
                    ),
                )
              }
            }

            if (pendingCount > 0) {
              Spacer(modifier = Modifier.width(8.dp))
              Button(
                onClick = { onUploadAllPending(allRecordings) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("upload_all_button"),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = MidnightNavy,
                  ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              ) {
                Icon(
                  Icons.Rounded.CloudUpload,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("সব পাঠান ($pendingCount)")
              }
            }
          }
        }

        if (filtered.isEmpty()) {
          item {
            Card(
              modifier =
                Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
              shape = MaterialTheme.shapes.large,
              colors = CardDefaults.cardColors(containerColor = SlateCard),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_recordings),
                  contentDescription = "খালি রেকর্ডিং তালিকা",
                  modifier =
                    Modifier.fillMaxWidth()
                      .height(170.dp)
                      .clip(MaterialTheme.shapes.medium),
                  contentScale = ContentScale.Crop,
                )
                Text(
                  text =
                    if (allRecordings.isEmpty()) "এখনো কোনো কল রেকর্ড সংরক্ষিত হয়নি"
                    else "খুঁজে পাওয়া যায়নি",
                  style = MaterialTheme.typography.titleLarge,
                )
                Text(
                  text =
                    if (allRecordings.isEmpty())
                      "কল ও রেকর্ড ট্যাব থেকে কল করুন বা সরাসরি রেকর্ড শুরু করুন। সব রেকর্ডিং এখানে ও ডাটাবেসে সংরক্ষিত থাকবে।"
                    else "ফিল্টার পরিবর্তন করে আবার চেষ্টা করুন।",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(filtered, key = { it.id }) { recording ->
            val isThisPlaying = playbackState.activeRecordingId == recording.id
            val isUploading = uploadingIds.contains(recording.id)
            RecordingItemCard(
              recording = recording,
              isThisActiveAudio = isThisPlaying,
              isPlaying = isThisPlaying && playbackState.playing,
              positionMs = if (isThisPlaying) playbackState.positionMs else 0,
              durationMs =
                if (isThisPlaying && playbackState.durationMs > 0) playbackState.durationMs
                else (recording.durationSeconds * 1000L).toInt().coerceAtLeast(1),
              isUploading = isUploading,
              onTogglePlay = { onTogglePlay(recording) },
              onSeek = onSeekAudio,
              onUpload = { onUploadOne(recording) },
              onEdit = { editingTarget = recording },
              onDelete = { deletingTarget = recording },
            )
          }
        }
      }
    }
  }

  editingTarget?.let { target ->
    EditRecordingDialog(
      recording = target,
      onDismiss = { editingTarget = null },
      onSave = { name, notes ->
        onEditDetails(target.id, name, notes)
        editingTarget = null
      },
    )
  }

  deletingTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deletingTarget = null },
      title = { Text("রেকর্ডিং মুছে ফেলবেন?") },
      text = {
        Text(
          "${target.contactName.ifBlank { target.phoneNumber }} এর অডিও ফাইল এবং ডাটাবেস রেকর্ড স্থায়ীভাবে মুছে যাবে।"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteRecording(target)
            deletingTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralError),
        ) {
          Text("মুছে ফেলুন")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingTarget = null }) { Text("বাতিল") }
      },
    )
  }
}

@Composable
private fun RecordingItemCard(
  recording: CallRecording,
  isThisActiveAudio: Boolean,
  isPlaying: Boolean,
  positionMs: Int,
  durationMs: Int,
  isUploading: Boolean,
  onTogglePlay: () -> Unit,
  onSeek: (Int) -> Unit,
  onUpload: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val direction = CallDirection.safeValueOf(recording.callDirection)
  val status =
    if (isUploading) UploadStatus.UPLOADING else UploadStatus.safeValueOf(recording.uploadStatus)

  val (badgeBg, badgeFg) =
    when (status) {
      UploadStatus.UPLOADED -> EmeraldContainer to EmeraldBright
      UploadStatus.UPLOADING -> CyanContainer to CyanSecondary
      UploadStatus.PENDING -> AmberContainer to AmberWarning
      UploadStatus.FAILED -> CoralContainer to CoralError
    }

  val formattedDate =
    remember(recording.createdAt) {
      val date = recording.createdAt?.toDate() ?: Date()
      SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(date)
    }

  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
        .testTag("recording_card_${recording.id}"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = SlateCard),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(CircleShape)
              .background(SlateElevated),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              when (direction) {
                CallDirection.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
                CallDirection.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived
                CallDirection.MANUAL -> Icons.Rounded.Mic
              },
            contentDescription = direction.labelBn,
            tint = EmeraldBright,
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = recording.contactName.ifBlank { recording.phoneNumber },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              "${recording.phoneNumber} • ${formatDurationMmSs(recording.durationSeconds)} • ${formatFileSize(recording.fileSizeBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "$formattedDate • ${direction.labelBn}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Surface(color = badgeBg, shape = RoundedCornerShape(50)) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector =
                when (status) {
                  UploadStatus.UPLOADED -> Icons.Rounded.CloudDone
                  UploadStatus.FAILED -> Icons.Rounded.ErrorOutline
                  else -> Icons.Rounded.CloudUpload
                },
              contentDescription = null,
              modifier = Modifier.size(14.dp),
              tint = badgeFg,
            )
            Text(
              text = status.labelBn,
              style = MaterialTheme.typography.labelMedium,
              color = badgeFg,
            )
          }
        }
      }

      if (recording.notes.isNotBlank()) {
        Text(
          text = recording.notes,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      AnimatedVisibility(visible = isThisActiveAudio) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Slider(
            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
            onValueChange = { onSeek(it.toInt()) },
            valueRange = 0f..durationMs.toFloat(),
            colors =
              SliderDefaults.colors(
                thumbColor = EmeraldBright,
                activeTrackColor = EmeraldPrimary,
              ),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = formatDurationMmSs((positionMs / 1000L)),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = formatDurationMmSs((durationMs / 1000L)),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (recording.serverResponse.isNotBlank()) {
        Surface(
          color = MidnightNavy.copy(alpha = 0.6f),
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text =
              if (recording.httpResponseCode > 0) "HTTP ${recording.httpResponseCode}: ${recording.serverResponse}"
              else recording.serverResponse,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onTogglePlay,
            modifier = Modifier.minimumInteractiveComponentSize(),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (isPlaying) "বিরতি" else "শুনুন",
              tint = EmeraldBright,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (isPlaying) "থামান" else "শুনুন", color = EmeraldBright)
          }

          Button(
            onClick = onUpload,
            enabled = !isUploading,
            modifier = Modifier.minimumInteractiveComponentSize(),
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = SlateElevated,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          ) {
            if (isUploading) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = CyanSecondary,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                Icons.Rounded.CloudUpload,
                contentDescription = "ওয়েবসাইটে পাঠান",
                tint = CyanSecondary,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              if (status == UploadStatus.UPLOADED) "আবার পাঠান" else "ওয়েবসাইটে পাঠান"
            )
          }
        }

        Row {
          IconButton(
            onClick = onEdit,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              Icons.Rounded.Edit,
              contentDescription = "তথ্য এডিট করুন",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              Icons.Rounded.DeleteOutline,
              contentDescription = "রেকর্ডিং মুছুন",
              tint = CoralError,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EditRecordingDialog(
  recording: CallRecording,
  onDismiss: () -> Unit,
  onSave: (contactName: String, notes: String) -> Unit,
) {
  var contactName by remember(recording.id) { mutableStateOf(recording.contactName) }
  var notes by remember(recording.id) { mutableStateOf(recording.notes) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("কলের তথ্য সম্পাদনা") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = contactName,
          onValueChange = { contactName = it },
          label = { Text("নাম / শিরোনাম") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("নোট বা বিবরণ") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(onClick = { onSave(contactName, notes) }) { Text("সংরক্ষণ") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

private fun formatFileSize(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
  return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
