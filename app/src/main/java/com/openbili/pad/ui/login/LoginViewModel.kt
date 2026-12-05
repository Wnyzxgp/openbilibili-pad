package com.openbili.pad.ui.login

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.QrPoll
import com.openbili.pad.data.repo.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class QrStatus { WAITING, SCANNED, EXPIRED }

sealed interface LoginUiState {
    data object Loading : LoginUiState
    data class Error(val message: String) : LoginUiState
    data class Qr(val key: String, val url: String, val status: QrStatus) : LoginUiState
    data object Success : LoginUiState
}

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow<LoginUiState>(LoginUiState.Loading)
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    fun start() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            _state.value = LoginUiState.Loading
            val ticket = runCatchingCancellable { auth.createQr() }.getOrElse { error ->
                _state.value = LoginUiState.Error(com.openbili.pad.data.network.Errors.friendly(error, "二维码获取失败"))
                return@launch
            }
            _state.value = LoginUiState.Qr(ticket.key, ticket.url, QrStatus.WAITING)

            repeat(120) {
                delay(2000)
                when (val result = auth.pollQr(ticket.key)) {
                    is QrPoll.Success -> {
                        _state.value = LoginUiState.Success
                        return@launch
                    }

                    is QrPoll.Scanned -> {
                        _state.value = LoginUiState.Qr(ticket.key, ticket.url, QrStatus.SCANNED)
                    }

                    is QrPoll.Expired -> {
                        _state.value = LoginUiState.Qr(ticket.key, ticket.url, QrStatus.EXPIRED)
                        return@launch
                    }

                    is QrPoll.Failure -> {
                        _state.value = LoginUiState.Error(result.message)
                        return@launch
                    }

                    is QrPoll.Waiting -> Unit
                }
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
    }

    override fun onCleared() {
        stop()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { LoginViewModel(AppContainer.authRepository) }
        }
    }
}
