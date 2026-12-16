package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.domain.repository.*
import com.example.myapplication.data.repository.MockAuthRepository

class LoginViewModel(private val repository: AuthRepository = MockAuthRepository) : ViewModel() {
    var session by mutableStateOf<AuthSession?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    fun login() {
        if (loading || !validate()) return
        loading = true
        error = null
        viewModelScope.launch {
            try { session = repository.login(identifier.trim(), password); password = "" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "تعذر تسجيل الدخول" }
            finally { loading = false }
        }
    }
    var identifier by mutableStateOf("")
    var password by mutableStateOf("")
    var rememberMe by mutableStateOf(false)
    var identifierError by mutableStateOf<String?>(null)
        private set
    var passwordError by mutableStateOf<String?>(null)
        private set

    fun validate(): Boolean {
        val input = identifier.trim()
        identifierError = when {
            input.isEmpty() -> "أدخل البريد الإلكتروني أو رقم الهاتف"
            !input.matches(Regex("01[0125][0-9]{8}")) &&
                !input.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) -> "أدخل بريداً إلكترونياً أو رقم هاتف صحيحاً"
            else -> null
        }
        passwordError = if (password.length < 8) "كلمة المرور يجب أن تحتوي على 8 أحرف على الأقل." else null
        return identifierError == null && passwordError == null
    }
}
