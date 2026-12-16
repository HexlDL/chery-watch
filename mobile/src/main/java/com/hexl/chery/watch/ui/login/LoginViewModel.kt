package com.hexl.chery.watch.ui.login

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hexl.chery.watch.data.AuthException
import com.hexl.chery.watch.data.AuthRepository
import com.hexl.chery.watch.data.AuthSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val phone: String = "",
    val smsCode: String = "",
    val isLoading: Boolean = false,
    val smsCountdown: Int = 0,
    val errorMessage: String? = null,
    val session: AuthSession? = null
) {
    val phoneValid: Boolean get() = Regex("1[3-9][0-9]{9}").matches(phone.trim())
    val canSubmit: Boolean
        get() = phoneValid && !isLoading && Regex("[0-9]{4,8}").matches(smsCode)
}

sealed interface LoginEvent {
    data class PhoneChanged(val value: String) : LoginEvent
    data class SmsCodeChanged(val value: String) : LoginEvent
    data object SendSmsCode : LoginEvent
    data class CaptchaVerified(val phone: String, val proofJson: String) : LoginEvent
    data class CaptchaFailed(val message: String) : LoginEvent
    data object Submit : LoginEvent
    data object Logout : LoginEvent
    data object DismissError : LoginEvent
}

sealed interface LoginEffect {
    data class Message(val text: String) : LoginEffect
    data class ShowCaptcha(val phone: String) : LoginEffect
}

/** MVVM 中的 ViewModel：只处理 UI 状态与事件，网络细节交给 Repository。 */
class LoginViewModel(
    private val repository: AuthRepository
) : ViewModel() {

    private val restoredSession = repository.currentSession()

    private val _uiState = MutableStateFlow(
        LoginUiState(
            phone = restoredSession?.phone?.takeIf { it.isNotBlank() }.orEmpty(),
            session = restoredSession
        )
    )
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        // 冷启动已有登录态时，把会话补推给已配对的手表。
        repository.syncCurrentToWatch()
    }

    private val _effects = MutableSharedFlow<LoginEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<LoginEffect> = _effects.asSharedFlow()

    private var countdownJob: Job? = null

    fun onEvent(event: LoginEvent) {
        when (event) {
            is LoginEvent.PhoneChanged -> _uiState.update {
                it.copy(phone = event.value.filter { c -> c.isDigit() }.take(11), errorMessage = null)
            }

            is LoginEvent.SmsCodeChanged -> _uiState.update {
                it.copy(smsCode = event.value.filter { c -> c.isDigit() }.take(8), errorMessage = null)
            }

            LoginEvent.SendSmsCode -> {
                val current = _uiState.value
                if (current.smsCountdown == 0 && !current.isLoading && current.phoneValid) {
                    viewModelScope.launch {
                        _effects.emit(LoginEffect.ShowCaptcha(current.phone.trim()))
                    }
                }
            }

            is LoginEvent.CaptchaVerified -> sendSmsCode(event.phone, event.proofJson)

            is LoginEvent.CaptchaFailed -> _uiState.update {
                it.copy(isLoading = false, errorMessage = event.message)
            }

            LoginEvent.Submit -> submit()

            LoginEvent.Logout -> {
                countdownJob?.cancel()
                repository.logout()
                _uiState.update {
                    it.copy(phone = "", session = null, smsCode = "", smsCountdown = 0, errorMessage = null)
                }
                _effects.tryEmit(LoginEffect.Message("已退出登录"))
            }

            LoginEvent.DismissError -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun submit() {
        val current = _uiState.value
        if (!current.canSubmit) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val phone = current.phone.trim()
                val session = repository.loginWithSms(phone, current.smsCode)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        session = session,
                        smsCode = ""
                    )
                }
            } catch (e: AuthException) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message ?: "登录失败") }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "登录失败：${e.message ?: "未知错误"}") }
            }
        }
    }

    private fun sendSmsCode(phone: String, proofJson: String) {
        if (_uiState.value.smsCountdown > 0) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                repository.requestSmsCode(phone, proofJson)
                _uiState.update { it.copy(isLoading = false) }
                startCountdown()
                _effects.emit(LoginEffect.Message("验证码已发送，请注意查收"))
            } catch (e: AuthException) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.message ?: "验证码发送失败") }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "验证码发送失败：${e.message ?: "未知错误"}") }
            }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (seconds in 60 downTo 1) {
                _uiState.update { it.copy(smsCountdown = seconds) }
                delay(1000)
            }
            _uiState.update { it.copy(smsCountdown = 0) }
        }
    }

    override fun onCleared() {
        countdownJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LoginViewModel(AuthRepository.create(context)) as T
        }
    }
}
