package com.example.myapplication.domain.repository

import com.example.myapplication.domain.models.PatientNotification

interface NotificationRepository {
    suspend fun getNotifications(): List<PatientNotification>
    suspend fun markRead(id: String)
    suspend fun markAllRead()
}
