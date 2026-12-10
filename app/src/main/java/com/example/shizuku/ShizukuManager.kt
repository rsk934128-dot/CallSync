package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.BuildConfig
import com.example.recording.CallSyncCallAccessibilityService
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShizukuUiState(
  val isAppInstalled: Boolean = false,
  val isBinderAlive: Boolean = false,
  val hasPermission: Boolean = false,
  val shizukuUid: Int = -1,
  val isProvisioning: Boolean = false,
  val statusMessage: String? = null,
) {
  val isRootMode: Boolean
    get() = shizukuUid == 0

  val isReadyToProvision: Boolean
    get() = isBinderAlive && hasPermission
}

object ShizukuManager {
  private const val TAG = "ShizukuManager"
  private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
  private const val SHIZUKU_PERMISSION_REQUEST_CODE = 5104

  private val _state = MutableStateFlow(ShizukuUiState())
  val state: StateFlow<ShizukuUiState> = _state.asStateFlow()

  @Volatile private var initialized = false
  @Volatile private var appContext: Context? = null

  private val binderReceivedListener =
    Shizuku.OnBinderReceivedListener {
      appContext?.let { refreshState(it) }
    }

  private val binderDeadListener =
    Shizuku.OnBinderDeadListener {
      appContext?.let { refreshState(it) }
    }

  private val permissionResultListener =
    Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
      if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
        val granted = grantResult == PackageManager.PERMISSION_GRANTED
        appContext?.let { refreshState(it) }
        _state.value =
          _state.value.copy(
            statusMessage =
              if (granted) "Shizuku অনুমতি অনুমোদিত হয়েছে ✓"
              else "Shizuku অনুমতি প্রত্যাখ্যান করা হয়েছে",
          )
      }
    }

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (!initialized) {
      initialized = true
      try {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
      } catch (e: Exception) {
        Log.w(TAG, "Failed registering Shizuku listeners: ${e.message}")
      }
    }
    refreshState(ctx)
  }

  fun refreshState(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    val installed = isPackageInstalled(ctx, SHIZUKU_PACKAGE)
    val alive =
      try {
        Shizuku.pingBinder()
      } catch (_: Exception) {
        false
      }
    val hasPerm =
      if (alive) {
        try {
          !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
          false
        }
      } else {
        false
      }
    val uid =
      if (alive && hasPerm) {
        try {
          Shizuku.getUid()
        } catch (_: Exception) {
          -1
        }
      } else {
        -1
      }

    _state.value =
      _state.value.copy(
        isAppInstalled = installed,
        isBinderAlive = alive,
        hasPermission = hasPerm,
        shizukuUid = uid,
      )
  }

  fun requestPermission(context: Context) {
    refreshState(context)
    val current = _state.value
    if (!current.isBinderAlive) {
      _state.value =
        current.copy(
          statusMessage = "প্রথমে Shizuku অ্যাপ ওপেন করে Wireless Debugging / Start চালু করুন",
        )
      return
    }
    try {
      if (Shizuku.isPreV11()) {
        _state.value = current.copy(statusMessage = "Shizuku ভার্সন আপডেট করুন (v11+ প্রয়োজন)")
        return
      }
      if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
        refreshState(context)
        return
      }
      Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
    } catch (e: Exception) {
      _state.value = current.copy(statusMessage = "Shizuku অনুমতি চাওয়া যায়নি: ${e.message}")
    }
  }

  fun openShizukuAppOrDownload(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
    if (launchIntent != null) {
      launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      try {
        context.startActivity(launchIntent)
        return
      } catch (_: Exception) {}
    }

    val marketIntent =
      Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    try {
      context.startActivity(marketIntent)
    } catch (_: Exception) {
      val webIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      try {
        context.startActivity(webIntent)
      } catch (_: Exception) {}
    }
  }

  suspend fun provisionAllPermissionsViaShizuku(context: Context): Result<String> {
    val ctx = context.applicationContext
    refreshState(ctx)
    val snapshot = _state.value
    if (!snapshot.isBinderAlive) {
      return Result.failure(IllegalStateException("Shizuku চালু নেই"))
    }
    if (!snapshot.hasPermission) {
      return Result.failure(IllegalStateException("Shizuku অনুমতি দেওয়া হয়নি"))
    }

    _state.value = _state.value.copy(isProvisioning = true, statusMessage = null)

    return withContext(Dispatchers.IO) {
      val serviceArgs =
        Shizuku.UserServiceArgs(
          ComponentName(ctx, CallSyncShizukuServiceImpl::class.java),
        )
          .daemon(false)
          .processNameSuffix("shizuku_setup")
          .debuggable(BuildConfig.DEBUG)
          .version(BuildConfig.VERSION_CODE)

      var boundConnection: ServiceConnection? = null
      try {
        val bindPair =
          withTimeoutOrNull(9_000L) {
            bindUserServiceAsync(serviceArgs)
          }
            ?: return@withContext Result.failure(
              IllegalStateException("Shizuku সার্ভিসে সংযোগ করতে সময় বেশি লেগেছে")
            )

        val remote = bindPair.first
        boundConnection = bindPair.second

        val pkg = ctx.packageName
        val accessibilityComp = "$pkg/${CallSyncCallAccessibilityService::class.java.name}"

        // 1. Unlock Android 13-15 Restricted Settings (ACCESS_RESTRICTED_SETTINGS)
        remote.runShellCommand("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")

        // 2. Grant core runtime permissions
        val perms =
          buildList {
            add("android.permission.RECORD_AUDIO")
            add("android.permission.READ_PHONE_STATE")
            add("android.permission.READ_CALL_LOG")
            add("android.permission.READ_CONTACTS")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              add("android.permission.POST_NOTIFICATIONS")
            }
          }
        perms.forEach { perm ->
          remote.runShellCommand("pm grant $pkg $perm")
        }

        // 3. Background battery & power exemptions
        remote.runShellCommand("cmd deviceidle whitelist +$pkg")
        remote.runShellCommand("appops set $pkg RUN_IN_BACKGROUND allow")
        remote.runShellCommand("appops set $pkg RUN_ANY_IN_BACKGROUND allow")

        // 4. Enable CallSync Accessibility Service cleanly while preserving existing services
        val existingRaw =
          remote.runShellCommand("settings get secure enabled_accessibility_services")
            .removePrefix("OK:")
            .trim()
        val existingList =
          if (existingRaw.isBlank() || existingRaw.equals("null", ignoreCase = true)) {
            emptyList()
          } else {
            existingRaw.split(':').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }
          }
        val mergedList =
          if (existingList.any { it.equals(accessibilityComp, ignoreCase = true) }) {
            existingList
          } else {
            existingList + accessibilityComp
          }
        val joinedServices = mergedList.joinToString(":")
        val accRes =
          remote.runShellCommand(
            "settings put secure enabled_accessibility_services '$joinedServices'"
          )
        remote.runShellCommand("settings put secure accessibility_enabled 1")

        // 5. If running in Root mode (uid=0), unlock CAPTURE_AUDIO_OUTPUT AppOp when supported
        if (snapshot.isRootMode) {
          remote.runShellCommand("appops set $pkg CAPTURE_AUDIO_OUTPUT allow")
        }

        val accEnabledNow = CallSyncCallAccessibilityService.isEnabled(ctx)
        val msg =
          if (accEnabledNow || accRes.startsWith("OK:")) {
            "Shizuku দিয়ে Restricted Settings, Accessibility ও সব পারমিশন স্বয়ংক্রিয়ভাবে চালু হয়েছে ✓"
          } else {
            "মাইক্রোফোন ও Restricted Settings চালু হয়েছে ✓ — প্রয়োজনে Accessibility পেজ থেকে সুইচটি যাচাই করুন"
          }
        Result.success(msg)
      } catch (e: Exception) {
        Log.e(TAG, "Shizuku permission provisioning failed", e)
        Result.failure(e)
      } finally {
        boundConnection?.let { conn ->
          try {
            Shizuku.unbindUserService(serviceArgs, conn, true)
          } catch (_: Exception) {}
        }
        refreshState(ctx)
        _state.value = _state.value.copy(isProvisioning = false)
      }
    }
  }

  fun clearMessage() {
    _state.value = _state.value.copy(statusMessage = null)
  }

  private suspend fun bindUserServiceAsync(
    args: Shizuku.UserServiceArgs,
  ): Pair<ICallSyncShizukuService, ServiceConnection> =
    suspendCancellableCoroutine { cont ->
      val connection =
        object : ServiceConnection {
          override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = ICallSyncShizukuService.Stub.asInterface(binder)
            if (cont.isActive) {
              if (service != null) {
                cont.resume(service to this)
              } else {
                cont.cancel(IllegalStateException("Null Shizuku binder"))
              }
            }
          }

          override fun onServiceDisconnected(name: ComponentName?) {
            // No-op; coroutine resumes on connect or times out cleanly
          }
        }
      try {
        Shizuku.bindUserService(args, connection)
      } catch (e: Exception) {
        if (cont.isActive) cont.cancel(e)
      }
      cont.invokeOnCancellation {
        try {
          Shizuku.unbindUserService(args, connection, true)
        } catch (_: Exception) {}
      }
    }

  private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageName, 0)
      }
      true
    } catch (_: Exception) {
      false
    }
  }
}
