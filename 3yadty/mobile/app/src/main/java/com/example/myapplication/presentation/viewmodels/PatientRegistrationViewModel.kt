package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabaseAuthRepository
import com.example.myapplication.core.InputValidation
import com.example.myapplication.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class PatientRegistrationViewModel(
    private val repository: AuthRepository = SupabaseAuthRepository
) : ViewModel() {
    var name by mutableStateOf("")
    var phone by mutableStateOf("")
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var confirmPassword by mutableStateOf("")
    var acceptedTerms by mutableStateOf(false)
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var loading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var successMessage by mutableStateOf<String?>(null)
        private set

    fun validate(): Boolean {
        val result = mutableMapOf<String, String>()
        if (!InputValidation.isValidName(name, 3, 100)) result["name"] = "أدخل اسماً صحيحاً من 3 إلى 100 حرف"
        if (!InputValidation.isValidEgyptianMobile(phone)) result["phone"] = "أدخل رقم هاتف مصري صحيحاً"
        if (!InputValidation.isValidEmail(email)) result["email"] = "أدخل بريداً إلكترونياً صحيحاً"
        if (password.length < 8 || password.length > 72) result["password"] = "كلمة المرور يجب أن تكون من 8 إلى 72 حرفاً"
        if (confirmPassword.isEmpty() || confirmPassword != password) result["confirm"] = "تأكد من تطابق كلمة المرور"
        if (!acceptedTerms) result["terms"] = "يجب الموافقة على الشروط"
        errors = result
        return result.isEmpty()
    }

    fun register() {
        if (loading || !validate()) return
        loading = true
        errorMessage = null
        successMessage = null
        viewModelScope.launch {
            try {
                successMessage = repository.registerPatient(name, phone, email, password)
                password = ""
                confirmPassword = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: "تعذر إنشاء الحساب"
            } finally {
                loading = false
            }
        }
    }
}
