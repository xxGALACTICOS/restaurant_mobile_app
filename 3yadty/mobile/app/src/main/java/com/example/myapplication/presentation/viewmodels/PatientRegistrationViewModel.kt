package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel

class PatientRegistrationViewModel : ViewModel() {
    var name by mutableStateOf("")
    var phone by mutableStateOf("")
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var confirmPassword by mutableStateOf("")
    var acceptedTerms by mutableStateOf(false)
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    fun validate(): Boolean {
        val result = mutableMapOf<String, String>()
        if (name.isBlank()) result["name"] = "أدخل الاسم بالكامل"
        if (!phone.trim().matches(Regex("01[0125][0-9]{8}"))) result["phone"] = "أدخل رقم هاتف صحيحاً"
        if (!email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) result["email"] = "أدخل بريداً إلكترونياً صحيحاً"
        if (password.length < 8) result["password"] = "كلمة المرور يجب ألا تقل عن 8 أحرف"
        if (confirmPassword.isEmpty() || confirmPassword != password) result["confirm"] = "تأكد من تطابق كلمة المرور"
        if (!acceptedTerms) result["terms"] = "يجب الموافقة على الشروط"
        errors = result
        return result.isEmpty()
    }
}
