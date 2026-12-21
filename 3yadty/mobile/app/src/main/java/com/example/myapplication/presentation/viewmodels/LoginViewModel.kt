package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.domain.repository.*
import com.example.myapplication.data.repository.SupabaseAuthRepository
import com.example.myapplication.core.InputValidation

class LoginViewModel(private val repository: AuthRepository = SupabaseAuthRepository) : ViewModel() {
    var session by mutableStateOf<AuthSession?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var identifier by mutableStateOf("")
    var password by mutableStateOf("")
    var rememberMe by mutableStateOf(false)
    var identifierError by mutableStateOf<String?>(null)
        private set
    var passwordError by mutableStateOf<String?>(null)
        private set

    fun login() {
        if (loading || !validate()) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                session = repository.login(identifier.trim(), password)
                password = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "تعذر تسجيل الدخول"
            } finally {
                loading = false
            }
        }
    }

    fun validate(): Boolean {
        val input = identifier.trim()
        identifierError = when {
            input.isEmpty() -> "أدخل البريد الإلكتروني"
            !InputValidation.isValidEmail(input) -> "أدخل بريداً إلكترونياً صحيحاً"
            else -> null
        }
        passwordError = if (password.length !in 8..72) "كلمة المرور يجب أن تكون من 8 إلى 72 حرفاً." else null
        return identifierError == null && passwordError == null
    }
}
