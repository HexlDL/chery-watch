package com.hexl.chery.watch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hexl.chery.watch.ui.login.AuthRoot
import com.hexl.chery.watch.ui.login.LoginViewModel
import com.hexl.chery.watch.ui.permission.FirstLaunchPermissionRequests
import com.hexl.chery.watch.ui.theme.CherywatchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CherywatchTheme {
                App()
            }
        }
    }
}

@Composable
private fun App() {
    val viewModel: LoginViewModel = viewModel(factory = LoginViewModel.factory(LocalContext.current))
    FirstLaunchPermissionRequests()
    AuthRoot(viewModel = viewModel)
}
