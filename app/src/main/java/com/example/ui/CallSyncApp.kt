package com.example.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.recording.CallMonitorService
import com.example.ui.auth.signOutUser
import com.example.ui.screens.RecorderDialerScreen
import com.example.ui.screens.RecordingsLibraryScreen
import com.example.ui.screens.WebhookSetupScreen
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateSurface
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppDestination(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  RECORDER(
    route = "recorder_dialer",
    labelRes = R.string.nav_recorder,
    selectedIcon = Icons.Rounded.Mic,
    unselectedIcon = Icons.Outlined.Mic,
  ),
  RECORDINGS(
    route = "recordings_library",
    labelRes = R.string.nav_recordings,
    selectedIcon = Icons.Rounded.FolderCopy,
    unselectedIcon = Icons.Outlined.FolderCopy,
  ),
  WEBHOOK(
    route = "webhook_setup",
    labelRes = R.string.nav_webhook,
    selectedIcon = Icons.Rounded.CloudSync,
    unselectedIcon = Icons.Outlined.CloudSync,
  ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatedCallSyncShell(currentUser: FirebaseUser) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val vm: CallSyncViewModel =
    viewModel(
      key = currentUser.uid,
      factory =
        viewModelFactory {
          initializer {
            val app =
              checkNotNull(this[APPLICATION_KEY]) {
                "APPLICATION_KEY missing from CreationExtras"
              }
            val databaseId = app.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            CallSyncViewModel(
              appContext = app,
              repository = CallSyncRepository(db),
              webhookUploader = WebsiteWebhookUploader(),
              prefsStore = LocalPrefsStore(app),
              currentUserId = currentUser.uid,
              userEmail = currentUser.email.orEmpty(),
              userDisplayName = currentUser.displayName.orEmpty(),
            )
          }
        },
    )

  val userConfigState by vm.userConfigState.collectAsStateWithLifecycle()
  val recordingsState by vm.recordingsState.collectAsStateWithLifecycle()
  val logsState by vm.uploadLogsState.collectAsStateWithLifecycle()
  val liveState by vm.liveRecorderState.collectAsStateWithLifecycle()
  val playbackState by vm.playbackState.collectAsStateWithLifecycle()
  val autoSpeakerDuringCall by vm.autoSpeakerDuringCall.collectAsStateWithLifecycle()
  val actionMessage by vm.actionMessage.collectAsStateWithLifecycle()
  val uploadingIds by vm.uploadingIds.collectAsStateWithLifecycle()
  val isTestingWebhook by vm.isTestingWebhook.collectAsStateWithLifecycle()
  val lastTestResult by vm.lastTestResult.collectAsStateWithLifecycle()

  val requiredPermissions =
    remember {
      buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          add(Manifest.permission.POST_NOTIFICATIONS)
        }
      }.toTypedArray()
    }

  var permissionsGranted by remember {
    mutableStateOf(
      requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
      }
    )
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
      permissionsGranted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
      if (!permissionsGranted && result.isNotEmpty()) {
        // User denied core permission; UI banner stays visible for retry
      }
    }

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(actionMessage, liveState.statusMessage, playbackState.error) {
    val msg = actionMessage ?: liveState.statusMessage ?: playbackState.error
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      vm.clearMessage()
    }
  }

  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.RECORDER.route

  val userConfig = (userConfigState as? UiState.Success)?.data
  val recordingsList = (recordingsState as? UiState.Success)?.data.orEmpty()
  val autoRecordEnabled = userConfig?.autoRecordCalls ?: true

  val roleManager =
    remember(context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)
      } else {
        null
      }
    }
  val supportsCallScreeningRole =
    remember(roleManager) {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        roleManager?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true
    }
  var hasCallScreeningRole by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    )
  }
  val callScreeningLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        hasCallScreeningRole = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
      }
    }

  val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
  var isIgnoringBatteryOpt by remember {
    mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
  }
  val batterySettingsLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      isIgnoringBatteryOpt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

  LaunchedEffect(permissionsGranted, autoRecordEnabled) {
    if (permissionsGranted && autoRecordEnabled) {
      CallMonitorService.start(context)
    } else {
      CallMonitorService.stop(context)
    }
  }

  val navigateToTab: (AppDestination) -> Unit = { dest ->
    navController.navigate(dest.route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      containerColor = MidnightNavy,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = "CallSync",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = currentUser.email ?: currentUser.displayName.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { signOutUser(credentialManager, scope) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sign_out_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = "সাইন আউট",
              )
            }
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = SlateSurface,
              titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        )
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(containerColor = SlateSurface) {
            AppDestination.entries.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToTab(dest) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                colors =
                  NavigationBarItemDefaults.colors(
                    selectedIconColor = EmeraldBright,
                    selectedTextColor = EmeraldBright,
                    indicatorColor = EmeraldContainer,
                  ),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight(),
            containerColor = SlateSurface,
          ) {
            AppDestination.entries.forEach { dest ->
              val selected = currentRoute == dest.route
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToTab(dest) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                colors =
                  NavigationRailItemDefaults.colors(
                    selectedIconColor = EmeraldBright,
                    selectedTextColor = EmeraldBright,
                    indicatorColor = EmeraldContainer,
                  ),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          NavHost(
            navController = navController,
            startDestination = AppDestination.RECORDER.route,
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
          ) {
            composable(AppDestination.RECORDER.route) {
              RecorderDialerScreen(
                liveState = liveState,
                userConfig = userConfig,
                recordings = recordingsList,
                permissionsGranted = permissionsGranted,
                supportsCallScreeningRole = supportsCallScreeningRole,
                hasCallScreeningRole = hasCallScreeningRole,
                isIgnoringBatteryOpt = isIgnoringBatteryOpt,
                autoSpeakerDuringCall = autoSpeakerDuringCall,
                onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                onRequestCallScreeningRole = {
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && roleManager != null) {
                    callScreeningLauncher.launch(
                      roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    )
                  }
                },
                onOpenBatterySettings = {
                  batterySettingsLauncher.launch(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                  )
                },
                onToggleAutoRecord = { vm.toggleAutoRecordQuick(it) },
                onToggleAutoSpeaker = { vm.toggleAutoSpeakerDuringCall(it) },
                onStartRecording = { num, name -> vm.startManualRecording(context, num, name) },
                onStopRecording = { vm.stopRecording(context) },
                onDialCall = { num, name -> vm.dialNumber(context, num, name) },
                onOpenWebhookTab = { navigateToTab(AppDestination.WEBHOOK) },
              )
            }

            composable(AppDestination.RECORDINGS.route) {
              RecordingsLibraryScreen(
                recordingsState = recordingsState,
                playbackState = playbackState,
                uploadingIds = uploadingIds,
                onTogglePlay = { vm.togglePlay(it) },
                onSeekAudio = { vm.seekAudio(it) },
                onUploadOne = { vm.uploadRecordingToWebsite(it) },
                onUploadAllPending = { vm.uploadAllPending(it) },
                onEditDetails = { id, name, notes, tags ->
                  vm.updateRecordingDetails(id, name, notes, tags)
                },
                onDeleteRecording = { vm.deleteRecording(it) },
                onBatchAddTags = { recs, tags -> vm.batchAddTags(recs, tags) },
                onBatchDelete = { recs -> vm.batchDeleteRecordings(recs) },
              )
            }

            composable(AppDestination.WEBHOOK.route) {
              WebhookSetupScreen(
                userConfig = userConfig,
                uploadLogsState = logsState,
                isTestingWebhook = isTestingWebhook,
                lastTestResult = lastTestResult,
                onSaveSettings = { url, token, autoRec, autoUp, quality ->
                  vm.saveWebhookSettings(url, token, autoRec, autoUp, quality)
                },
                onTestConnection = { url, token -> vm.testWebhookConnection(url, token) },
              )
            }
          }
        }
      }
    }
  }
}
