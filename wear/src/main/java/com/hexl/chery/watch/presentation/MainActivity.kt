package com.hexl.chery.watch.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hexl.chery.watch.BuildConfig
import com.hexl.chery.watch.data.WatchDemoPrefs
import com.hexl.chery.watch.presentation.theme.CherywatchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // debug 构建支持两种方式看演示界面：
        // 1) 应用内“演示模式”开关（持久化，重启仍保留）
        // 2) adb shell am start ... --ez demo true
        val demoMode = BuildConfig.DEBUG && (
            intent?.getBooleanExtra(EXTRA_DEMO, false) == true ||
                WatchDemoPrefs(applicationContext).enabled
            )
        setContent {
            CherywatchTheme {
                val viewModel: WatchViewModel = viewModel(
                    factory = WatchViewModel.factory(application, demoMode)
                )
                WatchApp(viewModel = viewModel)
            }
        }
    }

    companion object {
        const val EXTRA_DEMO = "demo"
    }
}
