package com.louis.app.cavity.ui.account

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.Environment
import com.louis.app.cavity.domain.repository.AccountRepository
import com.louis.app.cavity.domain.repository.PrefsRepository
import com.louis.app.cavity.domain.error.ErrorReporter
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.network.response.ApiResponse
import com.louis.app.cavity.network.response.LoginResponse
import com.louis.app.cavity.util.save
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LoginEvent {
    data class UserFeedback(@param:StringRes val resId: Int) : LoginEvent
    data class UserFeedbackString(val message: String) : LoginEvent
    data class PrefillLastLogin(val login: String) : LoginEvent
    data object NavigateToConfirm : LoginEvent
    data object Confirmed : LoginEvent
    data object Deleted : LoginEvent
}

data class LoginUiState(
    val isLoading: Boolean = false,
    val account: LoginResponse? = null
)

class LoginViewModel(
    app: Application,
    private val prefsRepository: PrefsRepository,
    private val accountRepository: AccountRepository,
    private val errorReporter: ErrorReporter,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()
    private val _event = MutableSharedFlow<LoginEvent>(extraBufferCapacity = 1)
    val event: SharedFlow<LoginEvent> = _event.asSharedFlow()

    private var savedLoginResult: Boolean? by savedStateHandle save LOGIN_RESULT_KEY
    private var inConfirmationUser: String? by savedStateHandle save CONFIRMATION_USER_KEY
    private var savedSneakyTryCount: Int? by savedStateHandle save SNEAKY_TRY_COUNT_KEY

    fun login(email: String, password: String) {
        inConfirmationUser = email

        doApiCall(
            call = { accountRepository.login(email, password) },
            onSuccess = {
                prefsRepository.setApiToken(it.value.token)
                prefsRepository.setLastLogin(email)
                errorReporter.setScopeTag(ErrorReporter.USERNAME_ERROR_TAG, email)
                _uiState.update { state -> state.copy(account = it.value) }
            }
        )
    }

    fun register(email: String, password: String) {
        doApiCall(
            call = { accountRepository.register(email, password) },
            onSuccess = {
                emitEvent(LoginEvent.UserFeedback(R.string.confirm_mail_sent))
                inConfirmationUser = email
                emitEvent(LoginEvent.NavigateToConfirm)
            }
        )
    }

    fun confirmAccount(registrationCode: String) {
        val email = inConfirmationUser

        if (email == null) {
            emitEvent(LoginEvent.UserFeedback(R.string.base_error))
            return
        }

        doApiCall(
            call = { accountRepository.confirmAccount(email, registrationCode) },
            onSuccess = {
                prefsRepository.setLastLogin(inConfirmationUser ?: "")
                prefsRepository.setApiToken(it.value.token)
                inConfirmationUser = null
                emitEvent(LoginEvent.Confirmed)
                _uiState.update { state -> state.copy(account = it.value) }
            }
        )
    }

    fun silentLogin() {
        if ((savedSneakyTryCount ?: 0) >= 1) {
            return
        }

        viewModelScope.launch(IO) {
            val token = prefsRepository.apiToken.first()

            if (token.isBlank()) {
                return@launch
            }

            savedSneakyTryCount = (savedSneakyTryCount ?: 0) + 1
            val response = accountRepository.getAccount()

            if (response is ApiResponse.Success) {
                val email = response.value.email
                errorReporter.setScopeTag(ErrorReporter.USERNAME_ERROR_TAG, email)
                prefsRepository.setLastLogin(email)
                _uiState.update { it.copy(account = response.value) }
            }
        }
    }

    fun loadLastLogin() {
        viewModelScope.launch {
            val login = prefsRepository.lastLogin.first()
            emitEvent(LoginEvent.PrefillLastLogin(login))
        }
    }

    fun logout() {
        _uiState.update { it.copy(account = null) }

        viewModelScope.launch {
            prefsRepository.setApiToken("")
            errorReporter.removeScopeTag(ErrorReporter.USERNAME_ERROR_TAG)
        }
    }

    fun declareLostPassword(email: String) {
        doApiCall(
            call = { accountRepository.recoverPassword(email.trim()) },
            onSuccess = { emitEvent(LoginEvent.UserFeedback(R.string.reset_ok)) }
        )
    }

    fun deleteAccount(password: String) {
        uiState.value.account?.let { account ->
            doApiCall(
                call = { accountRepository.deleteAccount(account.email, password) },
                onSuccess = {
                    inConfirmationUser = null

                    prefsRepository.setLastLogin("")
                    prefsRepository.setApiToken("")
                    errorReporter.removeScopeTag(ErrorReporter.USERNAME_ERROR_TAG)
                    emitEvent(LoginEvent.Deleted)
                }
            )
        }
    }

    fun updateAccountLastUpdateLocally() {
        val deviceName = Environment.getDeviceName()
        val copy = uiState.value.account?.copy(
            lastUpdateTime = System.currentTimeMillis(),
            lastUser = deviceName
        )
        copy?.let { account -> _uiState.update { it.copy(account = account) } }
    }

    fun saveLoginResult(loginSuccessful: Boolean) {
        savedLoginResult = loginSuccessful
    }

    fun loginResultFlow(): Flow<Boolean?> {
        return savedStateHandle.getStateFlow<Boolean?>(LOGIN_RESULT_KEY, null)
    }

    private fun <T> doApiCall(
        call: suspend () -> ApiResponse<T>,
        onSuccess: suspend (ApiResponse.Success<T>) -> Unit
    ) {
        if (uiState.value.isLoading) {
            return
        }

        _uiState.update { it.copy(isLoading = true) }

        viewModelScope.launch(IO) {
            try {
                when (val response = call()) {
                    is ApiResponse.Success -> onSuccess(response)
                    is ApiResponse.Failure -> emitEvent(LoginEvent.UserFeedbackString(response.message))
                    is ApiResponse.UnknownError -> emitEvent(LoginEvent.UserFeedback(R.string.base_error))
                    is ApiResponse.UnregisteredError -> emitEvent(LoginEvent.NavigateToConfirm)
                    is ApiResponse.UnauthorizedError -> Unit
                }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun emitEvent(event: LoginEvent) {
        viewModelScope.launch {
            _event.emit(event)
        }
    }

    companion object {
        private const val LOGIN_RESULT_KEY = "login-result"
        private const val CONFIRMATION_USER_KEY = "confirmationUser"
        private const val SNEAKY_TRY_COUNT_KEY = "sneakyTryCount"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                LoginViewModel(
                    app = app,
                    prefsRepository = PrefsRepository.getInstance(app),
                    accountRepository = AccountRepository.getInstance(app),
                    errorReporter = ErrorReporterFactory.create(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
