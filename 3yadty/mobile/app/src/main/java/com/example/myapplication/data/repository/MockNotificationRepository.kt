package com.example.myapplication.data.repository

import com.example.myapplication.domain.models.*
import com.example.myapplication.domain.repository.NotificationRepository

object MockNotificationRepository : NotificationRepository {
    private val notifications = mutableListOf(
        PatientNotification("1", NotificationType.TurnApproaching, "دورك اقترب!", "متبقي 3 مرضى فقط قبل دورك في عيادة د. أحمد محمد.", "منذ 3 دقائق"),
        PatientNotification("2", NotificationType.QueueChanged, "تحديث ترتيب الدور", "تقدم الدور الحالي إلى المريض رقم 8، الانتظار المتوقع 25 دقيقة.", "منذ 15 دقيقة"),
        PatientNotification("3", NotificationType.Confirmed, "تم تأكيد الحجز", "تم تأكيد موعدك في عيادة د. أحمد محمد برقم دور 12.", "اليوم 01:30 م", true),
        PatientNotification("4", NotificationType.Delayed, "تأخير بسيط في العيادة", "سيبدأ د. خالد منصور الكشف بعد 15 دقيقة من الموعد المحدد.", "أمس 05:10 م", true),
        PatientNotification("5", NotificationType.Cancelled, "تم إلغاء الموعد", "تم إلغاء حجزك السابق في عيادة النور بناءً على طلبك.", "2 ديسمبر", true)
    )
    override suspend fun getNotifications() = notifications.toList()
    override suspend fun markRead(id: String) {
        val index = notifications.indexOfFirst { it.id == id }
        if (index >= 0) notifications[index] = notifications[index].copy(isRead = true)
    }
    override suspend fun markAllRead() {
        notifications.indices.forEach { notifications[it] = notifications[it].copy(isRead = true) }
    }
}
