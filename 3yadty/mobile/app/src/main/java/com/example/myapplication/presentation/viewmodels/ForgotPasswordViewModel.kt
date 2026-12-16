package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel

class ForgotPasswordViewModel : ViewModel() {
    var step by mutableStateOf(1)
        private set
    var identifier by mutableStateOf("")
    var code by mutableStateOf("")
    var password by mutableStateOf("")
    var confirmPassword by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
        private set

    fun next(): Boolean {
        error = when (step) {
            1 -> if (identifier.trim().matches(Regex("01[0125][0-9]{8}")) ||
                identifier.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) null
                else "أدخل بريداً إلكترونياً أو رقم هاتف صحيحاً"
            2 -> if (code.matches(Regex("[0-9]{6}"))) null else "أدخل رمزاً مكوناً من 6 أرقام"
            else -> when {
                password.length < 8 -> "كلمة المرور يجب ألا تقل عن 8 أحرف"
                password != confirmPassword -> "كلمتا المرور غير متطابقتين"
                else -> null
            }
        }
        if (error != null) return false
        if (step < 3) {
            step++
            return false
        }
        return true
    }

    fun back() {
        if (step > 1) step--
        error = null
        password = ""
        confirmPassword = ""
        if (step == 1) code = ""
    }
}
