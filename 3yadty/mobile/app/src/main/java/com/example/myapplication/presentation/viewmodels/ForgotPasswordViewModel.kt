package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabaseAuthRepository
import com.example.myapplication.core.InputValidation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class ForgotPasswordViewModel : ViewModel() {
    var email by mutableStateOf("")
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var sent by mutableStateOf(false)
        private set

    fun send() {
        if (loading || sent) return
        val value = email.trim()
        if (!InputValidation.isValidEmail(value)) {
            error = "أدخل بريداً إلكترونياً صحيحاً"
            return
        }
        loading = true
        error = null
        viewModelScope.launch {
            try {
                SupabaseAuthRepository.sendPasswordRecovery(value)
                sent = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "تعذر إرسال رابط الاستعادة"
            } finally {
                loading = false
            }
        }
    }
}
