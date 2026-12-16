package com.hexl.chery.watch.ui.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val PREFS_NAME = "app_permissions"
private const val KEY_FIRST_REQUESTED = "first_launch_permissions_requested"

private enum class PermissionStep { NOTIFICATION, BATTERY, SHORTCUT, DONE }

/**
 * 首次进入 App 时依次动态申请桌面直控所需的权限：
 * 1. 通知权限（Android 13+ 运行时权限弹窗）
 * 2. 忽略电池优化（系统确认弹窗）
 * 3. 桌面快捷方式权限（MIUI 权限编辑页）
 * 只在首次启动时执行一次，不阻塞后续流程。
 */
@Composable
fun FirstLaunchPermissionRequests() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val firstRun = remember { !prefs.getBoolean(KEY_FIRST_REQUESTED, false) }
    var step by remember {
        mutableStateOf(if (firstRun) initialStep(context) else PermissionStep.DONE)
    }

    LaunchedEffect(Unit) {
        if (firstRun) {
            prefs.edit().putBoolean(KEY_FIRST_REQUESTED, true).apply()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        step = stepAfter(context, PermissionStep.NOTIFICATION)
    }
    val batteryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        step = stepAfter(context, PermissionStep.BATTERY)
    }
    val shortcutLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        step = PermissionStep.DONE
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(step) {
        if (step == PermissionStep.DONE) return@LaunchedEffect
        // 系统页面返回时回调早于 onResume，等回到前台后再拉起下一个申请页
        lifecycleOwner.lifecycle.awaitResumed()
        when (step) {
            PermissionStep.NOTIFICATION -> {
                val launched = runCatching {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }.isSuccess
                if (!launched) step = stepAfter(context, PermissionStep.NOTIFICATION)
            }
            PermissionStep.BATTERY -> {
                val launched = runCatching {
                    batteryLauncher.launch(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }.isSuccess
                if (!launched) step = stepAfter(context, PermissionStep.BATTERY)
            }
            PermissionStep.SHORTCUT -> {
                val intent = miuiPermissionEditorIntent(context)
                val launched = intent != null && runCatching {
                    shortcutLauncher.launch(intent)
                }.isSuccess
                if (!launched) step = PermissionStep.DONE
            }
            PermissionStep.DONE -> Unit
        }
    }
}

private suspend fun Lifecycle.awaitResumed() {
    if (currentState.isAtLeast(Lifecycle.State.RESUMED)) return
    suspendCancellableCoroutine { cont ->
        val observer = object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (source.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    source.lifecycle.removeObserver(this)
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        addObserver(observer)
        cont.invokeOnCancellation { removeObserver(observer) }
    }
}

private fun initialStep(context: Context): PermissionStep = when {
    needsNotificationPermission(context) -> PermissionStep.NOTIFICATION
    needsBatteryExemption(context) -> PermissionStep.BATTERY
    miuiPermissionEditorIntent(context) != null -> PermissionStep.SHORTCUT
    else -> PermissionStep.DONE
}

private fun stepAfter(context: Context, current: PermissionStep): PermissionStep = when (current) {
    PermissionStep.NOTIFICATION -> when {
        needsBatteryExemption(context) -> PermissionStep.BATTERY
        miuiPermissionEditorIntent(context) != null -> PermissionStep.SHORTCUT
        else -> PermissionStep.DONE
    }
    PermissionStep.BATTERY -> {
        if (miuiPermissionEditorIntent(context) != null) PermissionStep.SHORTCUT else PermissionStep.DONE
    }
    PermissionStep.SHORTCUT, PermissionStep.DONE -> PermissionStep.DONE
}

private fun needsNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) != PackageManager.PERMISSION_GRANTED
}

private fun needsBatteryExemption(context: Context): Boolean = runCatching {
    val pm = context.getSystemService(PowerManager::class.java)
    !pm.isIgnoringBatteryOptimizations(context.packageName)
}.getOrDefault(false)

private fun isMiuiDevice(): Boolean {
    val prop = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val get = clazz.getMethod("get", String::class.java)
        get.invoke(null, "ro.miui.ui.version.name") as? String
    }.getOrNull()
    return !prop.isNullOrBlank() ||
        Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
}

private fun miuiPermissionEditorIntent(context: Context): Intent? {
    if (!isMiuiDevice()) return null
    val intent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
        setClassName(
            "com.miui.securitycenter",
            "com.miui.permcenter.permissions.PermissionsEditorActivity"
        )
        putExtra("extra_pkgname", context.packageName)
    }
    return if (intent.resolveActivity(context.packageManager) != null) intent else null
}
