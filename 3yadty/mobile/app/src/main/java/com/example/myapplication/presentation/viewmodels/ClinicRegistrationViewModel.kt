package com.example.myapplication.presentation.viewmodels

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabaseAuthRepository
import com.example.myapplication.core.InputValidation
import com.example.myapplication.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class ClinicRegistrationViewModel(
    private val repository: AuthRepository = SupabaseAuthRepository
) : ViewModel() {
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
    var loading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var successMessage by mutableStateOf<String?>(null)
        private set

    fun validate(): Boolean {
        val result = mutableMapOf<String, String>()
        if (!InputValidation.isValidName(clinicName, 3, 120)) result["clinicName"] = "اسم العيادة يجب أن يكون من 3 إلى 120 حرفاً"
        if (!InputValidation.isValidName(doctorName, 3, 100)) result["doctorName"] = "أدخل اسم الطبيب بشكل صحيح"
        if (specialization.trim().isEmpty() || specialization.trim().length > 100) result["specialization"] = "اختر التخصص"
        if (!InputValidation.isValidEgyptianMobile(phone)) result["phone"] = "أدخل رقم هاتف مصري صحيحاً"
        if (!InputValidation.isValidPositiveAmount(price)) result["price"] = "أدخل سعر كشف صحيحاً أكبر من صفر"
        if (!InputValidation.isValidEmail(email)) result["email"] = "أدخل بريداً إلكترونياً صحيحاً"
        if (address.trim().length !in 5..300) result["address"] = "أدخل عنواناً صحيحاً للعيادة"
        if (password.length !in 8..72) result["password"] = "كلمة المرور يجب أن تكون من 8 إلى 72 حرفاً"
        if (confirmPassword != password || confirmPassword.isEmpty()) result["confirmPassword"] = "تأكد من تطابق كلمة المرور"
        val locationSelected = selectedLatitude != null && selectedLongitude != null
        val locationInvalid = (selectedLatitude == null) != (selectedLongitude == null) ||
            (locationSelected && (!selectedLatitude!!.isFinite() || !selectedLongitude!!.isFinite() ||
                selectedLatitude!! !in -90.0..90.0 || selectedLongitude!! !in -180.0..180.0))
        if (locationInvalid) result["location"] = "حدد موقعاً صحيحاً على الخريطة"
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
                val registrationMessage = repository.registerClinic(
                    clinicName.trim(), doctorName.trim(), specialization.trim(), phone.trim(), email.trim(), address.trim(),
                    price.toDouble(), selectedLatitude, selectedLongitude, password
                )
                successMessage = if (imageUri != null) {
                    "$registrationMessage لم يتم رفع صورة العيادة لأن Storage لم يتم إعداده بعد."
                } else registrationMessage
                password = ""
                confirmPassword = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: "تعذر إنشاء حساب العيادة"
            } finally {
                loading = false
            }
        }
    }
}
