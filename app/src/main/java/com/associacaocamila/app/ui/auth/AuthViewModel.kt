package com.associacaocamila.app.ui.auth

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.associacaocamila.app.data.model.User
import com.associacaocamila.app.data.model.UserRole
import com.associacaocamila.app.data.model.UserStatus
import com.associacaocamila.app.data.repository.AuthRepository
import com.associacaocamila.app.data.repository.AuthRepositoryImpl
import com.associacaocamila.app.data.repository.UserRepository
import com.associacaocamila.app.data.repository.UserRepositoryImpl
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data object Idle : AuthUiState
    data object Loading : AuthUiState
    data class Success(val user: User) : AuthUiState
    data object PendingApproval : AuthUiState
    data class Error(val message: String) : AuthUiState
}

sealed interface SessionState {
    data object Loading : SessionState
    data class Authenticated(val user: User) : SessionState
    data object Unauthenticated : SessionState
}

sealed interface PasswordResetState {
    data object Idle : PasswordResetState
    data object Loading : PasswordResetState
    data class Success(val message: String) : PasswordResetState
    data class Error(val message: String) : PasswordResetState
}

class AuthViewModel(
    private val repository: AuthRepository = AuthRepositoryImpl(),
    private val userRepository: UserRepository = UserRepositoryImpl(),
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _passwordResetState = MutableStateFlow<PasswordResetState>(PasswordResetState.Idle)
    val passwordResetState: StateFlow<PasswordResetState> = _passwordResetState.asStateFlow()

    private val _sessionState = MutableStateFlow<SessionState>(SessionState.Loading)
    val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    init {
        checkSession()
    }

    fun checkSession() {
        viewModelScope.launch {
            _sessionState.value = SessionState.Loading
            val firebaseUser = Firebase.auth.currentUser
            if (firebaseUser == null) {
                _currentUser.value = null
                _sessionState.value = SessionState.Unauthenticated
                return@launch
            }

            userRepository.getUser(firebaseUser.uid)
                .onSuccess { user ->
                    _currentUser.value = user
                    _sessionState.value = SessionState.Authenticated(user)
                }
                .onFailure {
                    // Documento do usuário não encontrado no Firestore ou token expirado
                    signOut()
                }
        }
    }

    fun onLoginSuccess(user: User) {
        _currentUser.value = user
        _sessionState.value = SessionState.Authenticated(user)
    }

    fun updateCurrentUser(user: User) {
        _currentUser.value = user
        if (_sessionState.value is SessionState.Authenticated) {
            _sessionState.value = SessionState.Authenticated(user)
        }
    }

    fun login(email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            repository.signIn(email, password)
                .onSuccess { user ->
                    if (user.status == UserStatus.PENDING) {
                        _uiState.value = AuthUiState.PendingApproval
                    } else {
                        onLoginSuccess(user)
                        _uiState.value = AuthUiState.Success(user)
                    }
                }
                .onFailure { error ->
                    _uiState.value = AuthUiState.Error(mapErrorMessage(error))
                }
        }
    }

    fun register(name: String, email: String, password: String, role: UserRole) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            repository.signUp(name, email, password, role)
                .onSuccess {
                    // Regra institucional: qualquer novo cadastro entra como pendente para aprovação da ONG
                    _uiState.value = AuthUiState.PendingApproval
                }
                .onFailure { error ->
                    _uiState.value = AuthUiState.Error(mapErrorMessage(error))
                }
        }
    }

    fun sendPasswordResetEmail(email: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches()) {
            _passwordResetState.value = PasswordResetState.Error(
                "Por favor, informe um e-mail válido."
            )
            return
        }

        viewModelScope.launch {
            _passwordResetState.value = PasswordResetState.Loading
            repository.sendPasswordResetEmail(trimmedEmail)
                .onSuccess {
                    _passwordResetState.value = PasswordResetState.Success(
                        "Link de recuperação enviado! Verifique sua caixa de entrada e a pasta de spam."
                    )
                }
                .onFailure { error ->
                    _passwordResetState.value = PasswordResetState.Error(
                        mapPasswordResetErrorMessage(error)
                    )
                }
        }
    }

    fun resetPasswordResetState() {
        _passwordResetState.value = PasswordResetState.Idle
    }

    fun resetState() {
        _uiState.value = AuthUiState.Idle
    }

    fun signOut() {
        Firebase.auth.signOut()
        repository.signOut()
        _currentUser.value = null
        _sessionState.value = SessionState.Unauthenticated
        resetState()
    }

    private fun mapPasswordResetErrorMessage(throwable: Throwable): String {
        return when (throwable) {
            is FirebaseAuthInvalidUserException ->
                "Não encontramos uma conta associada a este e-mail. Confira o endereço informado ou procure a coordenação da ONG."
            is FirebaseAuthInvalidCredentialsException ->
                "O e-mail informado é inválido. Confira o endereço ou procure a coordenação da ONG."
            is FirebaseNetworkException ->
                "Sem conexão com a internet. Verifique sua rede ou procure a coordenação da ONG caso o problema persista."
            else ->
                "Não foi possível enviar o link de recuperação. Confira o e-mail informado ou procure a coordenação da ONG."
        }
    }

    private fun mapErrorMessage(throwable: Throwable): String {
        return when (throwable) {
            is FirebaseAuthInvalidUserException -> "Usuário não encontrado. Verifique o e-mail informado."
            is FirebaseAuthWeakPasswordException -> "A senha deve ter no mínimo 6 caracteres."
            is FirebaseAuthInvalidCredentialsException -> "E-mail ou senha incorretos."
            is FirebaseAuthUserCollisionException -> "Este e-mail já está cadastrado no sistema."
            is FirebaseNetworkException -> "Sem conexão com a internet. Verifique sua rede e tente novamente."
            else -> throwable.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Ocorreu um erro inesperado. Tente novamente."
        }
    }
}
