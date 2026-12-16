package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel

class ClinicRegistrationViewModel : ViewModel() {
    var clinicName by mutableStateOf("")
    var doctorName by mutableStateOf("")
    var phone by mutableStateOf("")
    var price by mutableStateOf("")
    var email by mutableStateOf("")
    var address by mutableStateOf("")
    var password by mutableStateOf("")
    var confirmPassword by mutableStateOf("")
    var specialization by mutableStateOf("")
    var imageUri by mutableStateOf<String?>(null)
    var selectedLatitude by mutableStateOf<Double?>(null)
    var selectedLongitude by mutableStateOf<Double?>(null)
    var selectedAddress by mutableStateOf("")
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    fun validate(): Boolean {
        val result = mutableMapOf<String, String>()
        if (clinicName.isBlank()) result["clinicName"] = "أدخل اسم العيادة"
        if (doctorName.isBlank()) result["doctorName"] = "أدخل اسم الطبيب"
        if (specialization.isBlank()) result["specialization"] = "اختر التخصص"
        if (!phone.trim().matches(Regex("01[0125][0-9]{8}"))) result["phone"] = "أدخل رقم هاتف صحيحاً"
        if (price.toIntOrNull()?.let { it > 0 } != true) result["price"] = "أدخل سعر كشف صحيحاً"
        if (!email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) result["email"] = "أدخل بريداً إلكترونياً صحيحاً"
        if (address.isBlank()) result["address"] = "أدخل عنوان العيادة"
        if (password.length < 8) result["password"] = "كلمة المرور يجب ألا تقل عن 8 أحرف"
        if (confirmPassword.isEmpty() || confirmPassword != password) result["confirmPassword"] = "تأكد من تطابق كلمة المرور"
        errors = result
        return result.isEmpty()
    }
}
