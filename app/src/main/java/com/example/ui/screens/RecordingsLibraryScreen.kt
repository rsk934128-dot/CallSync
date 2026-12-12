package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.recording.HiddenVaultStorage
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
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private enum class RecordingFilter(val labelBn: String) {
  ALL("সবগুলো"),
  UPLOADED("ওয়েবসাইটে গেছে"),
  PENDING("অপেক্ষমাণ"),
  FAILED("ব্যর্থ"),
  ANNOTATED("নোট/ট্যাগযুক্ত"),
}

@Composable
fun RecordingsLibraryScreen(
  recordingsState: UiState<List<CallRecording>>,
  playbackState: PlaybackState,
  uploadingIds: Set<String>,
  devices: List<RegisteredDevice> = emptyList(),
  currentDeviceId: String = "",
  requestedDeviceFilter: String? = null,
  onConsumeRequestedDeviceFilter: () -> Unit = {},
  onTogglePlay: (CallRecording) -> Unit,
  onSeekAudio: (Int) -> Unit,
  onToggleSpeechBoost: () -> Unit = {},
  onUploadOne: (CallRecording) -> Unit,
  onUploadAllPending: (List<CallRecording>) -> Unit,
  onEditDetails: (recordingId: String, contactName: String, notes: String, tags: List<String>) -> Unit,
  onDeleteRecording: (CallRecording) -> Unit,
  onBatchAddTags: (recordings: List<CallRecording>, tags: List<String>) -> Unit = { _, _ -> },
  onBatchDelete: (recordings: List<CallRecording>) -> Unit = {},
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(RecordingFilter.ALL) }
  var selectedTagFilter by remember { mutableStateOf<String?>(null) }
  var selectedDeviceFilter by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(requestedDeviceFilter) {
    if (!requestedDeviceFilter.isNullOrBlank()) {
      selectedDeviceFilter = requestedDeviceFilter
      onConsumeRequestedDeviceFilter()
    }
  }
  var selectedIds by remember { mutableStateOf(setOf<String>()) }
  var pendingExportPayload by remember { mutableStateOf<String?>(null) }
  var showBatchTagDialog by remember { mutableStateOf(false) }
  var showBatchDeleteConfirm by remember { mutableStateOf(false) }
  var editingTarget by remember { mutableStateOf<CallRecording?>(null) }
  var deletingTarget by remember { mutableStateOf<CallRecording?>(null) }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      val content = pendingExportPayload
      pendingExportPayload = null
      if (uri != null && content != null) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
          }
          Toast.makeText(context, "CSV এক্সপোর্ট সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(context, "CSV এক্সপোর্ট ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
      }
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      val content = pendingExportPayload
      pendingExportPayload = null
      if (uri != null && content != null) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
          }
          Toast.makeText(context, "JSON এক্সপোর্ট সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(context, "JSON এক্সপোর্ট ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
      }
    }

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
      val tagCounts =
        remember(allRecordings) {
          val counts = linkedMapOf<String, Int>()
          allRecordings.forEach { rec ->
            rec.tags
              .map { it.trim().removePrefix("#") }
              .filter { it.isNotEmpty() }
              .distinctBy { it.lowercase() }
              .forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
          }
          counts.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }
      val deviceLookup =
        remember(devices) {
          devices.associateBy { it.deviceId }
        }
      val deviceCounts =
        remember(allRecordings, deviceLookup, devices, currentDeviceId) {
          val counts = linkedMapOf<String, Pair<String, Int>>()
          devices
            .filter { it.platform.equals("ANDROID", ignoreCase = true) && it.deviceId.isNotBlank() }
            .forEach { dev ->
              val label = dev.deviceName.ifBlank { dev.deviceModel.ifBlank { "ফোন" } }
              counts[dev.deviceId] = label to 0
            }
          allRecordings.forEach { rec ->
            val devId = rec.deviceId.trim()
            if (devId.isNotEmpty()) {
              val resolvedName =
                deviceLookup[devId]?.deviceName?.ifBlank { deviceLookup[devId]?.deviceModel.orEmpty() }
                  ?: rec.deviceName.ifBlank { "ফোন (${devId.take(6)})" }
              val prevCount = counts[devId]?.second ?: 0
              counts[devId] = resolvedName to (prevCount + 1)
            }
          }
          counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Pair<String, Int>>> { it.key == currentDeviceId }.thenByDescending { it.value.second })
            .map { Triple(it.key, it.value.first, it.value.second) }
        }
      val searchTokens =
        remember(searchQuery) {
          searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

      val filtered =
        remember(allRecordings, searchTokens, selectedFilter, selectedTagFilter, selectedDeviceFilter, deviceLookup) {
          allRecordings.filter { item ->
            val status = UploadStatus.safeValueOf(item.uploadStatus)
            val matchesFilter =
              when (selectedFilter) {
                RecordingFilter.ALL -> true
                RecordingFilter.UPLOADED -> status == UploadStatus.UPLOADED
                RecordingFilter.PENDING ->
                  status == UploadStatus.PENDING || status == UploadStatus.UPLOADING
                RecordingFilter.FAILED -> status == UploadStatus.FAILED
                RecordingFilter.ANNOTATED -> item.notes.isNotBlank() || item.tags.isNotEmpty()
              }
            val matchesTag =
              selectedTagFilter == null ||
                item.tags.any { it.equals(selectedTagFilter, ignoreCase = true) }
            val matchesDevice =
              selectedDeviceFilter == null || item.deviceId == selectedDeviceFilter
            val resolvedDevName =
              deviceLookup[item.deviceId]?.deviceName?.ifBlank { item.deviceName } ?: item.deviceName
            val phoneDigits = item.phoneNumber.filter { it.isDigit() }
            val matchesSearch =
              searchTokens.isEmpty() ||
                searchTokens.all { tok ->
                  val tokDigits = tok.filter { it.isDigit() }
                  item.phoneNumber.lowercase().contains(tok) ||
                    item.contactName.lowercase().contains(tok) ||
                    item.notes.lowercase().contains(tok) ||
                    item.fileName.lowercase().contains(tok) ||
                    resolvedDevName.lowercase().contains(tok) ||
                    item.tags.any { it.lowercase().contains(tok) } ||
                    (tokDigits.length >= 2 && phoneDigits.contains(tokDigits))
                }
            matchesFilter && matchesTag && matchesDevice && matchesSearch
          }
        }

      val pendingCount =
        remember(allRecordings) {
          allRecordings.count {
            val st = UploadStatus.safeValueOf(it.uploadStatus)
            st == UploadStatus.PENDING || st == UploadStatus.FAILED
          }
        }

      val vaultSummary =
        remember(allRecordings) {
          HiddenVaultStorage.getHiddenVaultSummary(context)
        }

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Surface(
            color = EmeraldContainer.copy(alpha = 0.25f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, EmeraldBright.copy(alpha = 0.35f), MaterialTheme.shapes.medium),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text =
                  "গোপন ফোন ভল্টে ${vaultSummary.fileCount}টি লুকানো ফাইল (${formatFileSize(vaultSummary.totalBytes)}) • ওয়েবসাইট ভল্টেও অ্যাক্সেসযোগ্য",
                style = MaterialTheme.typography.labelMedium,
                color = EmeraldBright,
              )
            }
          }
        }
        item {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("নাম, নম্বর, নোট বা ট্যাগ দিয়ে খুঁজুন...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_search_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "সার্চ মুছুন")
                }
              }
            },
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

        if (tagCounts.isNotEmpty()) {
          item {
            LazyRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              item {
                FilterChip(
                  selected = selectedTagFilter == null,
                  onClick = { selectedTagFilter = null },
                  label = { Text("সব ট্যাগ") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = CyanContainer,
                      selectedLabelColor = CyanSecondary,
                    ),
                )
              }
              items(tagCounts, key = { it.first.lowercase() }) { (tag, count) ->
                val isSelected = selectedTagFilter.equals(tag, ignoreCase = true)
                FilterChip(
                  selected = isSelected,
                  onClick = { selectedTagFilter = if (isSelected) null else tag },
                  label = { Text("#$tag ($count)") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = CyanContainer,
                      selectedLabelColor = CyanSecondary,
                    ),
                )
              }
            }
          }
        }

        if (deviceCounts.isNotEmpty()) {
          item {
            LazyRow(
              modifier = Modifier.fillMaxWidth().testTag("device_filter_bar"),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              item {
                FilterChip(
                  selected = selectedDeviceFilter == null,
                  onClick = { selectedDeviceFilter = null },
                  label = { Text("সব ডিভাইস (${allRecordings.size})") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = EmeraldContainer,
                      selectedLabelColor = EmeraldBright,
                    ),
                )
              }
              items(deviceCounts, key = { it.first }) { (devId, devName, count) ->
                val isSelected = selectedDeviceFilter == devId
                val label =
                  if (devId == currentDeviceId) "এই ডিভাইস • $devName ($count)"
                  else "$devName ($count)"
                FilterChip(
                  selected = isSelected,
                  onClick = { selectedDeviceFilter = if (isSelected) null else devId },
                  label = { Text(label) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = CyanContainer,
                      selectedLabelColor = CyanSecondary,
                    ),
                )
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
                    else "ফিল্টার পরিবর্তন করুন অথবা সার্চ মুছে আবার চেষ্টা করুন।",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (allRecordings.isNotEmpty()) {
                  OutlinedButton(
                    onClick = {
                      searchQuery = ""
                      selectedFilter = RecordingFilter.ALL
                      selectedTagFilter = null
                      selectedDeviceFilter = null
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Text("সব ফিল্টার মুছুন")
                  }
                }
              }
            }
          }
        } else {
          if (searchQuery.isNotBlank() || selectedFilter != RecordingFilter.ALL || selectedTagFilter != null || selectedDeviceFilter != null) {
            item {
              Text(
                text = "ফলাফল: ${filtered.size}টি রেকর্ডিং",
                style = MaterialTheme.typography.labelMedium,
                color = EmeraldBright,
              )
            }
          }

          item {
            val filteredIds = remember(filtered) { filtered.map { it.id }.toSet() }
            val activeSelection = remember(selectedIds, allRecordings) {
              val validIds = allRecordings.map { it.id }.toSet()
              selectedIds.intersect(validIds)
            }
            val selectedVisibleCount = filteredIds.count { it in activeSelection }
            val selectAllState =
              when {
                filteredIds.isNotEmpty() && selectedVisibleCount == filteredIds.size -> ToggleableState.On
                selectedVisibleCount > 0 -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
              }
            Surface(
              color = if (activeSelection.isNotEmpty()) EmeraldContainer.copy(alpha = 0.42f) else SlateElevated.copy(alpha = 0.72f),
              shape = MaterialTheme.shapes.medium,
              modifier =
                Modifier.fillMaxWidth()
                  .border(
                    1.dp,
                    if (activeSelection.isNotEmpty()) EmeraldPrimary.copy(alpha = 0.55f) else SlateBorder,
                    MaterialTheme.shapes.medium,
                  )
                  .testTag("batch_selection_bar"),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                      Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable {
                          selectedIds =
                            if (selectAllState == ToggleableState.On) {
                              selectedIds - filteredIds
                            } else {
                              selectedIds + filteredIds
                            }
                        }
                        .padding(end = 8.dp),
                  ) {
                    TriStateCheckbox(
                      state = selectAllState,
                      onClick = {
                        selectedIds =
                          if (selectAllState == ToggleableState.On) {
                            selectedIds - filteredIds
                          } else {
                            selectedIds + filteredIds
                          }
                      },
                      colors =
                        CheckboxDefaults.colors(
                          checkedColor = EmeraldPrimary,
                          checkmarkColor = MidnightNavy,
                          uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                      modifier = Modifier.testTag("select_all_recordings_checkbox"),
                    )
                    Text(
                      text =
                        if (activeSelection.isNotEmpty()) "${activeSelection.size}টি সিলেক্ট করা"
                        else "সব সিলেক্ট (${filtered.size})",
                      style = MaterialTheme.typography.labelLarge,
                      color = if (activeSelection.isNotEmpty()) EmeraldBright else MaterialTheme.colorScheme.onSurface,
                    )
                  }

                  if (activeSelection.isNotEmpty()) {
                    IconButton(
                      onClick = { selectedIds = emptySet() },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_selection_button"),
                    ) {
                      Icon(Icons.Rounded.Close, contentDescription = "সিলেকশন বাতিল")
                    }
                  }
                }

                if (activeSelection.isNotEmpty()) {
                  val selectedList = remember(allRecordings, activeSelection) {
                    allRecordings.filter { it.id in activeSelection }
                  }
                  @OptIn(ExperimentalLayoutApi::class)
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    OutlinedButton(
                      onClick = { showBatchTagDialog = true },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_tag_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanSecondary)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("ট্যাগ", color = CyanSecondary)
                    }
                    OutlinedButton(
                      onClick = {
                        pendingExportPayload = buildRecordingsCsv(selectedList)
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                        exportCsvLauncher.launch("callsync-recordings-$stamp.csv")
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_export_csv_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("CSV এক্সপোর্ট", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        pendingExportPayload = buildRecordingsJson(selectedList)
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                        exportJsonLauncher.launch("callsync-recordings-$stamp.json")
                      },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_export_json_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("JSON এক্সপোর্ট", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = { showBatchDeleteConfirm = true },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_delete_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = CoralError)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("মুছুন", color = CoralError)
                    }
                  }
                }
              }
            }
          }

          items(filtered, key = { it.id }) { recording ->
            val isThisPlaying = playbackState.activeRecordingId == recording.id
            val isThisLoadingAudio = playbackState.loadingRecordingId == recording.id
            val isUploading = uploadingIds.contains(recording.id)
            val isSelected = recording.id in selectedIds
            val resolvedDeviceLabel =
              deviceLookup[recording.deviceId]?.deviceName?.ifBlank {
                deviceLookup[recording.deviceId]?.deviceModel.orEmpty()
              } ?: recording.deviceName
            val isFromCurrentDevice =
              recording.deviceId.isBlank() || recording.deviceId == currentDeviceId
            RecordingItemCard(
              modifier = Modifier.animateItem(),
              recording = recording,
              deviceLabel = resolvedDeviceLabel,
              isFromCurrentDevice = isFromCurrentDevice,
              searchTokens = searchTokens,
              selectedTagFilter = selectedTagFilter,
              isSelected = isSelected,
              isThisActiveAudio = isThisPlaying,
              isLoadingAudio = isThisLoadingAudio,
              isPlaying = isThisPlaying && playbackState.playing,
              speechBoostEnabled = playbackState.speechBoostEnabled,
              positionMs = if (isThisPlaying) playbackState.positionMs else 0,
              durationMs =
                if (isThisPlaying && playbackState.durationMs > 0) playbackState.durationMs
                else (recording.durationSeconds * 1000L).toInt().coerceAtLeast(1),
              isUploading = isUploading,
              onToggleSelect = {
                selectedIds =
                  if (recording.id in selectedIds) selectedIds - recording.id
                  else selectedIds + recording.id
              },
              onTogglePlay = { onTogglePlay(recording) },
              onSeek = onSeekAudio,
              onToggleSpeechBoost = onToggleSpeechBoost,
              onUpload = { onUploadOne(recording) },
              onTagClick = { clickedTag ->
                selectedTagFilter =
                  if (selectedTagFilter.equals(clickedTag, ignoreCase = true)) null else clickedTag
              },
              onEdit = { editingTarget = recording },
              onDelete = { deletingTarget = recording },
            )
          }
        }
      }
    }
  }

  val allItemsForBatch = (recordingsState as? UiState.Success)?.data.orEmpty()
  val selectedRecordingsForBatch =
    remember(allItemsForBatch, selectedIds) {
      allItemsForBatch.filter { it.id in selectedIds }
    }
  val dialogSuggestedTags =
    remember(allItemsForBatch) {
      (listOf("গুরুত্বপূর্ণ", "ফলো-আপ", "ক্লায়েন্ট", "অর্ডার", "ব্যক্তিগত") +
          allItemsForBatch.flatMap { it.tags }.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() })
        .distinctBy { it.lowercase() }
    }

  if (showBatchTagDialog && selectedRecordingsForBatch.isNotEmpty()) {
    BatchTagDialog(
      selectedCount = selectedRecordingsForBatch.size,
      suggestedTags = dialogSuggestedTags,
      onDismiss = { showBatchTagDialog = false },
      onApply = { tags ->
        onBatchAddTags(selectedRecordingsForBatch, tags)
        showBatchTagDialog = false
        selectedIds = emptySet()
      },
    )
  }

  if (showBatchDeleteConfirm && selectedRecordingsForBatch.isNotEmpty()) {
    AlertDialog(
      onDismissRequest = { showBatchDeleteConfirm = false },
      title = { Text("${selectedRecordingsForBatch.size}টি রেকর্ডিং মুছে ফেলবেন?") },
      text = {
        Text(
          "নির্বাচিত ${selectedRecordingsForBatch.size}টি কল রেকর্ডিংয়ের অডিও এবং ক্লাউড ডাটাবেস রেকর্ড স্থায়ীভাবে মুছে যাবে।"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onBatchDelete(selectedRecordingsForBatch)
            showBatchDeleteConfirm = false
            selectedIds = emptySet()
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralError),
        ) {
          Text("সবগুলো মুছুন")
        }
      },
      dismissButton = {
        TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("বাতিল") }
      },
    )
  }

  editingTarget?.let { target ->
    EditRecordingDialog(
      recording = target,
      suggestedTags = dialogSuggestedTags,
      onDismiss = { editingTarget = null },
      onSave = { name, notes, tags ->
        onEditDetails(target.id, name, notes, tags)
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
  modifier: Modifier = Modifier,
  recording: CallRecording,
  deviceLabel: String,
  isFromCurrentDevice: Boolean,
  searchTokens: List<String>,
  selectedTagFilter: String?,
  isSelected: Boolean,
  isThisActiveAudio: Boolean,
  isLoadingAudio: Boolean,
  isPlaying: Boolean,
  speechBoostEnabled: Boolean,
  positionMs: Int,
  durationMs: Int,
  isUploading: Boolean,
  onToggleSelect: () -> Unit,
  onTogglePlay: () -> Unit,
  onSeek: (Int) -> Unit,
  onToggleSpeechBoost: () -> Unit,
  onUpload: () -> Unit,
  onTagClick: (String) -> Unit,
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

  val cardInteraction = remember { MutableInteractionSource() }
  val isHovered by cardInteraction.collectIsHoveredAsState()
  val isPressed by cardInteraction.collectIsPressedAsState()
  var entered by remember(recording.id) { mutableStateOf(false) }
  LaunchedEffect(recording.id) { entered = true }
  val entryAlpha by
    animateFloatAsState(
      targetValue = if (entered) 1f else 0f,
      animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
      label = "recording_card_entry_alpha",
    )
  val cardScale by
    animateFloatAsState(
      targetValue =
        when {
          isPressed -> 0.988f
          isHovered -> 1.018f
          else -> 1f
        },
      animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
      label = "recording_card_hover_scale",
    )

  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .hoverable(interactionSource = cardInteraction)
        .graphicsLayer {
          alpha = entryAlpha
          scaleX = cardScale
          scaleY = cardScale
        }
        .border(
          width = if (isSelected) 1.5.dp else 1.dp,
          color = if (isSelected || isHovered) EmeraldBright.copy(alpha = if (isSelected) 1f else 0.55f) else SlateBorder,
          shape = MaterialTheme.shapes.large,
        )
        .testTag("recording_card_${recording.id}"),
    shape = MaterialTheme.shapes.large,
    colors =
      CardDefaults.cardColors(
        containerColor = if (isSelected) EmeraldContainer.copy(alpha = 0.28f) else SlateCard
      ),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Checkbox(
          checked = isSelected,
          onCheckedChange = { onToggleSelect() },
          colors =
            CheckboxDefaults.colors(
              checkedColor = EmeraldPrimary,
              checkmarkColor = MidnightNavy,
              uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("select_checkbox_${recording.id}"),
        )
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
            text =
              highlightSearchMatches(
                text = recording.contactName.ifBlank { recording.phoneNumber },
                tokens = searchTokens,
                highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                highlightFg = EmeraldBright,
              ),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              highlightSearchMatches(
                text =
                  "${recording.phoneNumber} • ${formatDurationMmSs(recording.durationSeconds)} • ${formatFileSize(recording.fileSizeBytes)}",
                tokens = searchTokens,
                highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                highlightFg = EmeraldBright,
              ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "$formattedDate • ${direction.labelBn}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val hasWebAudio = recording.audioUrl.isNotBlank() || recording.audioChunkCount > 0L
          Text(
            text =
              when {
                !isFromCurrentDevice && hasWebAudio -> "অন্য ডিভাইস • ক্লাউড ভল্ট থেকে শুনুন ✓"
                !isFromCurrentDevice -> "অন্য ডিভাইস • ক্লাউড সিঙ্ক অপেক্ষমাণ"
                hasWebAudio -> "ফোন ভল্টে লুকানো • ওয়েবে প্লেযোগ্য ✓"
                else -> "ফোন ভল্টে লুকানো • ওয়েবে সিঙ্ক অপেক্ষমাণ"
              },
            style = MaterialTheme.typography.labelSmall,
            color = if (hasWebAudio) EmeraldBright else AmberWarning,
          )
          if (deviceLabel.isNotBlank()) {
            Text(
              text =
                if (isFromCurrentDevice) "ডিভাইস: এই ফোন ($deviceLabel)"
                else "ডিভাইস: $deviceLabel",
              style = MaterialTheme.typography.labelSmall,
              color = CyanSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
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

      if (recording.tags.isNotEmpty()) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          recording.tags.forEach { tag ->
            val isTagActive = selectedTagFilter.equals(tag, ignoreCase = true)
            Surface(
              color = if (isTagActive) EmeraldContainer else CyanContainer,
              shape = RoundedCornerShape(50),
              modifier =
                Modifier.border(
                    1.dp,
                    if (isTagActive) EmeraldBright else CyanSecondary.copy(alpha = 0.35f),
                    RoundedCornerShape(50),
                  )
                  .clip(RoundedCornerShape(50))
                  .clickable { onTagClick(tag) },
            ) {
              Text(
                text =
                  highlightSearchMatches(
                    text = "#$tag",
                    tokens = searchTokens,
                    highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
                    highlightFg = EmeraldBright,
                  ),
                style = MaterialTheme.typography.labelSmall,
                color = if (isTagActive) EmeraldBright else CyanSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }
      }

      if (recording.notes.isNotBlank()) {
        Text(
          text =
            highlightSearchMatches(
              text = recording.notes,
              tokens = searchTokens,
              highlightBg = EmeraldPrimary.copy(alpha = 0.28f),
              highlightFg = EmeraldBright,
            ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      AnimatedVisibility(
        visible = isThisActiveAudio,
        enter =
          slideInVertically(
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            initialOffsetY = { -it / 2 },
          ) +
            expandVertically(
              animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
              expandFrom = Alignment.Top,
            ) +
            fadeIn(animationSpec = tween(durationMillis = 280)),
        exit =
          slideOutVertically(
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            targetOffsetY = { -it / 3 },
          ) +
            shrinkVertically(
              animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
              shrinkTowards = Alignment.Top,
            ) +
            fadeOut(animationSpec = tween(durationMillis = 180)),
      ) {
        val playerPulseTransition = rememberInfiniteTransition(label = "player_border_pulse")
        val animatedBorderAlpha =
          if (isPlaying) {
            playerPulseTransition.animateFloat(
              initialValue = 0.28f,
              targetValue = 0.72f,
              animationSpec =
                infiniteRepeatable(
                  animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                  repeatMode = RepeatMode.Reverse,
                ),
              label = "player_border_alpha",
            ).value
          } else {
            0.32f
          }
        Surface(
          color = MidnightNavy.copy(alpha = 0.78f),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .testTag("active_audio_player_bar")
              .border(1.dp, EmeraldPrimary.copy(alpha = animatedBorderAlpha), MaterialTheme.shapes.medium),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                EqualizerPulseIndicator(isPlaying = isPlaying)
                Text(
                  text = if (isPlaying) "এখন চলছে" else "বিরতি",
                  style = MaterialTheme.typography.labelMedium,
                  color = EmeraldBright,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              FilterChip(
                selected = speechBoostEnabled,
                onClick = onToggleSpeechBoost,
                label = {
                  Text(
                    text = if (speechBoostEnabled) "ভয়েস বুস্ট +14dB ✓" else "সাধারণ ভয়েস",
                    style = MaterialTheme.typography.labelSmall,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldContainer,
                    selectedLabelColor = EmeraldBright,
                  ),
                modifier = Modifier.testTag("speech_boost_toggle"),
              )
            }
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
            enabled = !isLoadingAudio,
            modifier = Modifier.minimumInteractiveComponentSize(),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          ) {
            if (isLoadingAudio) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = EmeraldBright,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("লোড হচ্ছে...", color = EmeraldBright)
            } else {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "বিরতি" else "শুনুন",
                tint = EmeraldBright,
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(if (isPlaying) "থামান" else "শুনুন", color = EmeraldBright)
            }
          }

          val needsCloudSync = recording.audioUrl.isBlank() && recording.audioChunkCount == 0L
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
              when {
                needsCloudSync -> "ওয়েবে সিঙ্ক"
                status == UploadStatus.UPLOADED -> "আবার পাঠান"
                else -> "ওয়েবসাইটে পাঠান"
              }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditRecordingDialog(
  recording: CallRecording,
  suggestedTags: List<String>,
  onDismiss: () -> Unit,
  onSave: (contactName: String, notes: String, tags: List<String>) -> Unit,
) {
  var contactName by remember(recording.id) { mutableStateOf(recording.contactName) }
  var notes by remember(recording.id) { mutableStateOf(recording.notes) }
  var tags by remember(recording.id) { mutableStateOf(recording.tags) }
  var newTagInput by remember(recording.id) { mutableStateOf("") }

  fun mergeTags(existing: List<String>, rawInput: String): List<String> {
    val parsed =
      rawInput
        .split(',', '\n')
        .map { it.trim().removePrefix("#").take(32) }
        .filter { it.isNotEmpty() }
    if (parsed.isEmpty()) return existing
    val next = existing.toMutableList()
    for (item in parsed) {
      if (next.size >= 10) break
      if (next.none { it.equals(item, ignoreCase = true) }) {
        next.add(item)
      }
    }
    return next
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("নোট, ট্যাগ ও কলের তথ্য") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = contactName,
          onValueChange = { contactName = it },
          label = { Text("নাম / শিরোনাম") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 500) notes = it },
          label = { Text("সার্চেবল নোট (${notes.length}/500)") },
          placeholder = { Text("পরে সার্চ করে খুঁজে পাওয়ার মতো নোট লিখুন...") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = "ট্যাগ (${tags.size}/10)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestedTags.forEach { preset ->
            val selected = tags.any { it.equals(preset, ignoreCase = true) }
            FilterChip(
              selected = selected,
              onClick = {
                tags =
                  if (selected) tags.filterNot { it.equals(preset, ignoreCase = true) }
                  else if (tags.size < 10) tags + preset
                  else tags
              },
              label = { Text(preset) },
            )
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = newTagInput,
            onValueChange = { if (it.length <= 64) newTagInput = it },
            placeholder = { Text("কাস্টম ট্যাগ (কমা দিয়ে একাধিক)...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val merged = mergeTags(tags, newTagInput)
              if (merged.size > tags.size) {
                tags = merged
                newTagInput = ""
              }
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "ট্যাগ যোগ করুন", tint = EmeraldBright)
          }
        }
        if (tags.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            tags.forEach { tag ->
              Surface(
                color = CyanContainer,
                shape = RoundedCornerShape(50),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                ) {
                  Text("#$tag", style = MaterialTheme.typography.labelSmall, color = CyanSecondary)
                  IconButton(
                    onClick = { tags = tags.filterNot { it == tag } },
                    modifier = Modifier.size(28.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Close,
                      contentDescription = "ট্যাগ সরান",
                      modifier = Modifier.size(14.dp),
                      tint = CoralError,
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(contactName, notes, mergeTags(tags, newTagInput))
        }
      ) {
        Text("সংরক্ষণ")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchTagDialog(
  selectedCount: Int,
  suggestedTags: List<String>,
  onDismiss: () -> Unit,
  onApply: (List<String>) -> Unit,
) {
  var chosenTags by remember { mutableStateOf(listOf<String>()) }
  var customInput by remember { mutableStateOf("") }

  fun mergeTags(existing: List<String>, rawInput: String): List<String> {
    val parsed =
      rawInput
        .split(',', '\n')
        .map { it.trim().removePrefix("#").take(32) }
        .filter { it.isNotEmpty() }
    val next = existing.toMutableList()
    for (item in parsed) {
      if (next.size >= 10) break
      if (next.none { it.equals(item, ignoreCase = true) }) {
        next.add(item)
      }
    }
    return next
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${selectedCount}টি রেকর্ডিংয়ে ট্যাগ দিন") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestedTags.forEach { preset ->
            val selected = chosenTags.any { it.equals(preset, ignoreCase = true) }
            FilterChip(
              selected = selected,
              onClick = {
                chosenTags =
                  if (selected) chosenTags.filterNot { it.equals(preset, ignoreCase = true) }
                  else if (chosenTags.size < 10) chosenTags + preset
                  else chosenTags
              },
              label = { Text(preset) },
            )
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = customInput,
            onValueChange = { if (it.length <= 64) customInput = it },
            placeholder = { Text("কাস্টম ট্যাগ (কমা দিয়ে একাধিক)...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val merged = mergeTags(chosenTags, customInput)
              if (merged.size > chosenTags.size) {
                chosenTags = merged
                customInput = ""
              }
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "ট্যাগ যোগ করুন", tint = EmeraldBright)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val finalTags = mergeTags(chosenTags, customInput)
          if (finalTags.isNotEmpty()) {
            onApply(finalTags)
          }
        }
      ) {
        Text("ট্যাগ যুক্ত করুন")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

@Composable
private fun EqualizerPulseIndicator(isPlaying: Boolean) {
  val transition = rememberInfiniteTransition(label = "audio_eq_pulse")
  val durations = remember { listOf(420, 340, 480, 380, 460) }
  val animatedHeights =
    durations.mapIndexed { idx, duration ->
      val liveTarget =
        if (isPlaying) {
          transition.animateFloat(
            initialValue = 0.24f,
            targetValue = 1f,
            animationSpec =
              infiniteRepeatable(
                animation = tween(durationMillis = duration, delayMillis = idx * 60),
                repeatMode = RepeatMode.Reverse,
              ),
            label = "eq_bar_$idx",
          ).value
        } else {
          0.26f
        }
      animateFloatAsState(
        targetValue = liveTarget,
        animationSpec = tween(durationMillis = if (isPlaying) 90 else 220),
        label = "eq_bar_smooth_$idx",
      ).value
    }

  val pulseScale =
    if (isPlaying) {
      transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.24f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "eq_halo_scale",
      ).value
    } else {
      1f
    }

  val pulseAlpha =
    if (isPlaying) {
      transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "eq_halo_alpha",
      ).value
    } else {
      0f
    }

  Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
    Box(
      modifier =
        Modifier.size(36.dp)
          .graphicsLayer {
            scaleX = pulseScale
            scaleY = pulseScale
            alpha = pulseAlpha
          }
          .border(1.5.dp, EmeraldBright, RoundedCornerShape(10.dp))
    )
    Box(
      contentAlignment = Alignment.BottomCenter,
      modifier =
        Modifier.size(36.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(EmeraldPrimary.copy(alpha = if (isPlaying) 0.18f else 0.10f))
          .border(
            1.dp,
            EmeraldPrimary.copy(alpha = if (isPlaying) 0.6f else 0.3f),
            RoundedCornerShape(10.dp),
          )
          .padding(horizontal = 5.dp, vertical = 7.dp),
    ) {
      Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        modifier = Modifier.height(20.dp),
      ) {
        animatedHeights.forEachIndexed { idx, fraction ->
          Box(
            modifier =
              Modifier.width(3.dp)
                .height((18f * fraction).dp)
                .clip(RoundedCornerShape(50))
                .background(if (idx % 2 == 0) EmeraldBright else CyanSecondary)
          )
        }
      }
    }
  }
}

private fun highlightSearchMatches(
  text: String,
  tokens: List<String>,
  highlightBg: Color,
  highlightFg: Color,
): AnnotatedString {
  if (tokens.isEmpty() || text.isEmpty()) return AnnotatedString(text)
  val lower = text.lowercase()
  val ranges = mutableListOf<IntRange>()
  for (tok in tokens) {
    var startIndex = lower.indexOf(tok)
    while (startIndex >= 0) {
      ranges.add(startIndex until (startIndex + tok.length))
      startIndex = lower.indexOf(tok, startIndex + tok.length)
    }
  }
  if (ranges.isEmpty()) return AnnotatedString(text)

  val sorted = ranges.sortedBy { it.first }
  val merged = mutableListOf<IntRange>()
  for (range in sorted) {
    val last = merged.lastOrNull()
    if (last == null || range.first > last.last + 1) {
      merged.add(range)
    } else {
      merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
    }
  }

  return buildAnnotatedString {
    append(text)
    for (range in merged) {
      addStyle(
        style =
          SpanStyle(
            background = highlightBg,
            color = highlightFg,
            fontWeight = FontWeight.SemiBold,
          ),
        start = range.first,
        end = range.last + 1,
      )
    }
  }
}

private fun buildRecordingsCsv(recordings: List<CallRecording>): String {
  fun esc(v: String): String {
    return if (v.contains(',') || v.contains('"') || v.contains('\n') || v.contains('\r')) {
      "\"${v.replace("\"", "\"\"")}\""
    } else {
      v
    }
  }
  val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
  val header =
    listOf(
      "id",
      "phoneNumber",
      "contactName",
      "callDirection",
      "durationSeconds",
      "fileSizeBytes",
      "fileName",
      "notes",
      "tags",
      "uploadStatus",
      "audioUrl",
      "createdAt",
    ).joinToString(",")
  val rows =
    recordings.map { rec ->
      val createdIso = rec.createdAt?.toDate()?.let { isoFmt.format(it) } ?: ""
      listOf(
          rec.id,
          rec.phoneNumber,
          rec.contactName,
          rec.callDirection,
          rec.durationSeconds.toString(),
          rec.fileSizeBytes.toString(),
          rec.fileName,
          rec.notes,
          rec.tags.joinToString("; "),
          rec.uploadStatus,
          rec.audioUrl,
          createdIso,
        )
        .joinToString(",") { esc(it) }
    }
  return "\uFEFF" + (listOf(header) + rows).joinToString("\r\n")
}

private fun buildRecordingsJson(recordings: List<CallRecording>): String {
  val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
  val items = JSONArray()
  for (rec in recordings) {
    val obj = JSONObject()
    obj.put("id", rec.id)
    obj.put("phoneNumber", rec.phoneNumber)
    obj.put("contactName", rec.contactName)
    obj.put("callDirection", rec.callDirection)
    obj.put("durationSeconds", rec.durationSeconds)
    obj.put("fileSizeBytes", rec.fileSizeBytes)
    obj.put("fileName", rec.fileName)
    obj.put("notes", rec.notes)
    obj.put("tags", JSONArray(rec.tags))
    obj.put("uploadStatus", rec.uploadStatus)
    obj.put("audioUrl", rec.audioUrl)
    obj.put("audioChunkCount", rec.audioChunkCount)
    obj.put("createdAt", rec.createdAt?.toDate()?.let { isoFmt.format(it) } ?: "")
    items.put(obj)
  }
  val root = JSONObject()
  root.put("exportedAt", isoFmt.format(Date()))
  root.put("exportedCount", recordings.size)
  root.put("recordings", items)
  return root.toString(2)
}

private fun formatFileSize(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
  return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
