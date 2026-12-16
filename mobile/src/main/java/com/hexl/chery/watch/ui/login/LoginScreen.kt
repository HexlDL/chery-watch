package com.hexl.chery.watch.ui.login

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hexl.chery.watch.R
import com.hexl.chery.watch.ui.main.MainContent
import com.hexl.chery.watch.ui.main.MainViewModel
import com.hexl.chery.watch.ui.theme.AppTheme
import com.hexl.chery.watch.ui.theme.CherywatchTheme
import io.github.cheryvehiclesdk.SliderCaptchaDialog
import io.github.cheryvehiclesdk.SliderSession

/** 登录/主页根路由：会话存在时直接进入主页，否则展示登录页。 */
@Composable
fun AuthRoot(viewModel: LoginViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var captchaDialog by remember { mutableStateOf<Dialog?>(null) }

    DisposableEffect(Unit) {
        onDispose { captchaDialog?.dismiss() }
    }

    // 进入主页后清掉登录页残留的提示条，避免退出登录时又弹出旧的「登录成功」。
    val session = state.session
    LaunchedEffect(session != null) {
        if (session != null) snackbarHostState.currentSnackbarData?.dismiss()
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LoginEffect.Message -> snackbarHostState.showSnackbar(effect.text)

                is LoginEffect.ShowCaptcha -> {
                    val activity = context.findActivity()
                    if (activity == null) {
                        viewModel.onEvent(LoginEvent.CaptchaFailed("无法打开验证页面"))
                        return@collect
                    }
                    try {
                        val sliderSession = SliderSession(effect.phone)
                        captchaDialog = SliderCaptchaDialog.show(activity, sliderSession) { result ->
                            captchaDialog = null
                            result.onSuccess { completed ->
                                try {
                                    val proof = completed.consume(effect.phone)
                                    viewModel.onEvent(
                                        LoginEvent.CaptchaVerified(effect.phone, proof.toString())
                                    )
                                } catch (_: Exception) {
                                    viewModel.onEvent(LoginEvent.CaptchaFailed("验证结果已失效，请重试"))
                                }
                            }.onFailure { error ->
                                val message = when {
                                    error.message?.contains("cancel", true) == true -> "已取消验证"
                                    error.message?.contains("expired", true) == true -> "验证已过期，请重试"
                                    else -> "验证失败：${error.message ?: "未知错误"}"
                                }
                                viewModel.onEvent(LoginEvent.CaptchaFailed(message))
                            }
                        }
                    } catch (e: Exception) {
                        viewModel.onEvent(
                            LoginEvent.CaptchaFailed("无法加载验证组件：${e.message ?: "请更新 Android System WebView"}")
                        )
                    }
                }
            }
        }
    }

    if (session != null) {
        val homeViewModel: com.hexl.chery.watch.ui.home.HomeViewModel = viewModel(
            key = "home-${session.phone}-${session.loginAtMillis}",
            factory = com.hexl.chery.watch.ui.home.HomeViewModel.factory(context, session)
        )
        val mainViewModel: MainViewModel = viewModel(
            key = "main-${session.phone}-${session.loginAtMillis}",
            factory = MainViewModel.factory(context, session)
        )
        val logout = { viewModel.onEvent(LoginEvent.Logout) }
        com.hexl.chery.watch.ui.home.HomeRoot(
            homeViewModel = homeViewModel,
            session = session,
            onLogout = logout,
            vehicleContent = {
                com.hexl.chery.watch.ui.main.MainContent(
                    viewModel = mainViewModel
                )
            }
        )
    } else {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = AppTheme.palette.pageBg
        ) { innerPadding ->
            LoginScreen(state = state, onEvent = viewModel::onEvent, modifier = Modifier.padding(innerPadding))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun LoginScreen(state: LoginUiState, onEvent: (LoginEvent) -> Unit, modifier: Modifier = Modifier) {
    val palette = AppTheme.palette
    val focusManager: FocusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val canSendCode = !state.isLoading && state.phoneValid && state.smsCountdown == 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.pageBg)
    ) {
        // 顶部一层柔和的淡紫渐变，避免纯色背景过于单调。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(palette.accentSoft, palette.pageBg.copy(alpha = 0f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp)
                .padding(top = 68.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.ic_brand_logo),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(26.dp))
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = "欢迎登录",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = palette.title
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "登录后即可查看车辆与远程控制",
                fontSize = 14.sp,
                color = palette.sub
            )
            Spacer(Modifier.height(34.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(palette.cardBg)
                    .padding(22.dp)
            ) {
                Text(
                    text = "验证码登录",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.title
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "使用手机号接收验证码登录",
                    fontSize = 12.sp,
                    color = palette.sub
                )
                Spacer(Modifier.height(18.dp))

                OutlinedTextField(
                    value = state.phone,
                    onValueChange = { onEvent(LoginEvent.PhoneChanged(it)) },
                    label = { Text("手机号") },
                    prefix = {
                        Text("+86 ", color = palette.sub, fontWeight = FontWeight.Medium)
                    },
                    singleLine = true,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(16.dp),
                    colors = loginFieldColors(palette),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.smsCode,
                    onValueChange = { onEvent(LoginEvent.SmsCodeChanged(it)) },
                    label = { Text("验证码") },
                    singleLine = true,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(16.dp),
                    colors = loginFieldColors(palette),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        onEvent(LoginEvent.Submit)
                    }),
                    trailingIcon = {
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (canSendCode) palette.accentSoft else palette.tagBg)
                                .clickable(enabled = canSendCode) {
                                    onEvent(LoginEvent.SendSmsCode)
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (state.smsCountdown > 0) {
                                    "${state.smsCountdown}s 后重发"
                                } else {
                                    "获取验证码"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (canSendCode) palette.accentText else palette.sub
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (state.errorMessage != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.errorBg)
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = state.errorMessage,
                            color = palette.errorFg,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        onEvent(LoginEvent.Submit)
                    },
                    enabled = state.canSubmit,
                    shape = RoundedCornerShape(16.dp),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        disabledElevation = 0.dp
                    ),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color.White,
                        disabledContainerColor = palette.accentSoft,
                        disabledContentColor = palette.sub
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text(
                            text = "登录",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = buildAnnotatedString {
                    append("登录即表示同意")
                    withStyle(SpanStyle(color = palette.accentText)) { append("《用户协议》") }
                    append("和")
                    withStyle(SpanStyle(color = palette.accentText)) { append("《隐私政策》") }
                },
                fontSize = 12.sp,
                color = palette.sub
            )
        }
    }
}

@Composable
private fun loginFieldColors(palette: com.hexl.chery.watch.ui.theme.AppPalette) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = palette.title,
    unfocusedTextColor = palette.title,
    disabledTextColor = palette.sub,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    cursorColor = palette.accent,
    focusedBorderColor = palette.accent,
    unfocusedBorderColor = palette.line,
    disabledBorderColor = palette.line,
    focusedLabelColor = palette.accentText,
    unfocusedLabelColor = palette.sub,
    disabledLabelColor = palette.sub
)

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    CherywatchTheme {
        LoginScreen(state = LoginUiState(phone = ""), onEvent = {})
    }
}
