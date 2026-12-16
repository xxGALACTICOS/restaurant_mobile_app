package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel

class LoginViewModel : ViewModel() {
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
