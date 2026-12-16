package com.example.myapplication.domain.models

enum class NotificationType { TurnApproaching, QueueChanged, Confirmed, Delayed, Cancelled, Reminder }

data class PatientNotification(
    val id: String,
    val type: NotificationType,
    val title: String,
    val message: String,
    val timeLabel: String,
    val isRead: Boolean = false
)
