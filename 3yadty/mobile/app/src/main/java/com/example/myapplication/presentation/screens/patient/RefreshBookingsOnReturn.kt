package com.example.myapplication.presentation.screens.patient

import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.myapplication.data.repository.SupabasePatientStore
import kotlinx.coroutines.launch

@Composable
internal fun RefreshBookingsOnReturn() {
    val scope = rememberCoroutineScope()
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val job = if (resumed) scope.launch {
            runCatching { SupabasePatientStore.refreshBookings() }
        } else null
        resumed = true
        onPauseOrDispose { job?.cancel() }
    }
}
