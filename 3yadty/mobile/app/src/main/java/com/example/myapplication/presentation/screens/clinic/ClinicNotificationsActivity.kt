package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.MyApplicationTheme

private val NotificationPrimary = Color(0xFF0D9488)
private val NotificationBackground = Color(0xFFF6F8FC)
private val NotificationMuted = Color(0xFF64748B)
private val NotificationBorder = Color(0xFFE2E8F0)

private data class ClinicNotification(
    val id: Int,
    val title: String,
    val message: String,
    val time: String,
    val symbol: String,
    val iconBackground: Color,
    val iconColor: Color,
    val unread: Boolean = false,
    val highlighted: Boolean = false
)

class ClinicNotificationsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicNotificationsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun ClinicNotificationsScreen(onBack: () -> Unit) {
    val notifications = remember {
        mutableStateListOf(
            ClinicNotification(
                id = 1,
                title = "حجز جديد #CC-4083",
                message = "حجز أحمد محمود علي موعداً في الفترة المسائية (دور #13).",
                time = "منذ دقيقتين",
                symbol = "▣",
                iconBackground = Color.White,
                iconColor = Color(0xFF0F766E),
                unread = true,
                highlighted = true
            ),
            ClinicNotification(
                id = 2,
                title = "تسجيل حضور مريض",
                message = "وصلت المريضة نورهان السيد (دور #9) وهي في صالة الانتظار.",
                time = "منذ 10 دقائق",
                symbol = "✓",
                iconBackground = Color(0xFFDCFCE7),
                iconColor = Color(0xFF166534),
                unread = true,
                highlighted = true
            ),
            ClinicNotification(
                id = 3,
                title = "تنبيه المساعد الذكي",
                message = "ارتفع متوسط الانتظار إلى 25 دقيقة. يُنصح بتأكيد إشعار التحديث للمرضى.",
                time = "منذ 25 دقيقة",
                symbol = "✦",
                iconBackground = Color(0xFFFEF3C7),
                iconColor = Color(0xFF92400E)
            ),
            ClinicNotification(
                id = 4,
                title = "إلغاء موعد",
                message = "ألغى المريض طارق نبيل موعده المقرر الساعة 04:15 م.",
                time = "اليوم 01:05 م",
                symbol = "×",
                iconBackground = Color(0xFFFEE2E2),
                iconColor = Color(0xFF991B1B)
            ),
            ClinicNotification(
                id = 5,
                title = "ملخص الإيرادات اليومي",
                message = "بلغت إيرادات أمس 4,500 ج.م من 15 كشفاً مكتملاً.",
                time = "أمس 10:30 م",
                symbol = "ج.م",
                iconBackground = Color(0xFFCCFBF1),
                iconColor = Color(0xFF0F766E)
            )
        )
    }

    Scaffold(
        containerColor = NotificationBackground,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, NotificationBorder)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = onBack) {
                            Text("→", color = Color(0xFF0F172A),
                                style = MaterialTheme.typography.headlineSmall)
                        }
                        Text("إشعارات العيادة", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                    }
                    TextButton(
                        onClick = {
                            notifications.indices.forEach { index ->
                                notifications[index] = notifications[index].copy(unread = false)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("تحديد الكل كمقروء", style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF0F766E))
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            notifications.forEach { notification ->
                NotificationCard(
                    notification = notification,
                    onClick = {
                        val index = notifications.indexOfFirst { it.id == notification.id }
                        if (index >= 0) {
                            notifications[index] = notifications[index].copy(unread = false)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun NotificationCard(
    notification: ClinicNotification,
    onClick: () -> Unit
) {
    val cardBackground = if (notification.highlighted && notification.unread) {
        Color(0xFFCCFBF1)
    } else {
        Color.White
    }
    val cardBorder = if (notification.highlighted && notification.unread) {
        NotificationPrimary
    } else {
        NotificationBorder
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = cardBackground),
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.size(40.dp)
                    .background(notification.iconBackground, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(notification.symbol, color = notification.iconColor,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            Column(modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(notification.title, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                    if (notification.unread) {
                        Box(
                            modifier = Modifier.padding(start = 8.dp).size(9.dp)
                                .background(NotificationPrimary, RoundedCornerShape(50))
                        )
                    }
                }
                Text(notification.message, style = MaterialTheme.typography.bodySmall,
                    color = if (notification.highlighted && notification.unread)
                        Color(0xFF0F766E) else Color(0xFF0F172A))
                Text(notification.time, style = MaterialTheme.typography.labelSmall,
                    color = NotificationMuted)
            }
        }
    }
}
