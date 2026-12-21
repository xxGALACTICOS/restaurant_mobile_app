package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.domain.repository.ProfileRepository
import com.example.myapplication.core.InputValidation

class EditProfileViewModel(private val repository: ProfileRepository = PatientRepositories.profile) : ViewModel() {
    var name by mutableStateOf(repository.name)
    var phone by mutableStateOf(repository.phone)
    var email by mutableStateOf(repository.email)
    var imageUri by mutableStateOf(repository.imageUri)
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var loading by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set
    var successMessage by mutableStateOf<String?>(null)
        private set
    var requestError by mutableStateOf<String?>(null)
        private set

    fun save() {
        if (loading) return
        val result = mutableMapOf<String, String>()
        if (!InputValidation.isValidName(name, 3, 100)) result["name"] = "أدخل اسماً صحيحاً من 3 إلى 100 حرف"
        if (!InputValidation.isValidEgyptianMobile(phone)) result["phone"] = "رقم الهاتف المصري غير صحيح"
        if (!InputValidation.isValidEmail(email)) result["email"] = "البريد الإلكتروني غير صحيح"
        if (email.trim() != repository.email.trim()) {
            result["email"] = "تغيير البريد الإلكتروني يحتاج تأكيداً منفصلاً؛ لم يتم تغيير البريد."
        }
        errors = result
        if (result.isNotEmpty()) return
        loading = true
        requestError = null
        successMessage = null
        viewModelScope.launch {
            try {
                val imageChanged = imageUri != repository.imageUri
                repository.update(name.trim(), phone.trim(), email.trim(), repository.imageUri)
                if (imageChanged) {
                    imageUri = repository.imageUri
                    successMessage = "تم حفظ الاسم ورقم الهاتف. رفع الصورة غير متاح حالياً حتى إعداد Storage."
                } else {
                    successMessage = "تم حفظ بيانات الملف الشخصي."
                }
                saved = true
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { requestError = e.message ?: "تعذر حفظ البيانات. حاول مرة أخرى." }
            finally { loading = false }
        }
    }
}
