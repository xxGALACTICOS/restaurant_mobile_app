package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabaseNotificationRepository
import com.example.myapplication.domain.models.PatientNotification
import com.example.myapplication.domain.repository.NotificationRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

class NotificationsViewModel(
    private val repository: NotificationRepository = SupabaseNotificationRepository
) : ViewModel() {
    var items by mutableStateOf<List<PatientNotification>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { refresh() }
    fun refresh() = update {}
    fun markRead(id: String) = update { repository.markRead(id) }
    fun markAllRead() = update { repository.markAllRead() }

    private fun update(action: suspend () -> Unit) {
        if (loading) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                action()
                items = repository.getNotifications()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "تعذر تحديث الإشعارات. حاول مرة أخرى." }
            finally { loading = false }
        }
    }
}
