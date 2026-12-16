package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.domain.repository.ProfileRepository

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
    var requestError by mutableStateOf<String?>(null)
        private set

    fun save() {
        if (loading) return
        val result = mutableMapOf<String, String>()
        if (name.isBlank()) result["name"] = "أدخل الاسم بالكامل"
        if (!phone.trim().matches(Regex("01[0125][0-9]{8}"))) result["phone"] = "رقم الهاتف غير صحيح"
        if (!email.trim().matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) result["email"] = "البريد الإلكتروني غير صحيح"
        errors = result
        if (result.isNotEmpty()) return
        loading = true
        requestError = null
        viewModelScope.launch {
            try { repository.update(name.trim(), phone.trim(), email.trim(), imageUri); saved = true }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { requestError = "تعذر حفظ البيانات" }
            finally { loading = false }
        }
    }
}
