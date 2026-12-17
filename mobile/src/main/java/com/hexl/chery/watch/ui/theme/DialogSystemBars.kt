package com.hexl.chery.watch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/**
 * 全屏 Dialog 拥有独立的 Window，不会继承 Activity 的状态栏/导航栏图标明暗设置。
 * 浅色模式下若仍使用默认的白色系统栏图标，状态栏文字会叠在浅色页面背景上难以辨认；
 * 这里按当前深浅模式同步对话框窗口的系统栏图标配色。
 */
@Composable
internal fun DialogSystemBars() {
    val dark = isSystemInDarkTheme()
    val view = LocalView.current
    val window = remember(view) {
        var parent = view.parent
        var provider: DialogWindowProvider? = null
        while (parent != null) {
            if (parent is DialogWindowProvider) {
                provider = parent
                break
            }
            parent = parent.parent
        }
        provider?.window
    } ?: return

    DisposableEffect(window, dark) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        onDispose {}
    }
}
