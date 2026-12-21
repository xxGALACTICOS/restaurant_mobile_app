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
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.remote.SupabaseRuntime
import kotlinx.coroutines.launch
import com.example.myapplication.ui.theme.MyApplicationTheme

private val NotificationPrimary = Color(0xFF0D9488)
private val NotificationBackground = Color(0xFFF6F8FC)
private val NotificationMuted = Color(0xFF64748B)
private val NotificationBorder = Color(0xFFE2E8F0)

private data class ClinicNotification(
    val id: String,
    val title: String,
    val message: String,
    val time: String,
    val symbol: String,
    val iconBackground: Color,
    val iconColor: Color,
    val unread: Boolean = false,
    val highlighted: Boolean = false
)

private fun relativeNotificationTime(value: String): String {
    val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
        isLenient = false
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }
    val timestamp = runCatching { parser.parse(value.take(19)) }.getOrNull() ?: return value
    val minutes = ((System.currentTimeMillis() - timestamp.time) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> "الآن"
        minutes < 60 -> "منذ " + minutes + " دقيقة"
        minutes < 1440 -> "منذ " + (minutes / 60) + " ساعة"
        else -> "منذ " + (minutes / 1440) + " يوم"
    }
}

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
    val notifications = remember { mutableStateListOf<ClinicNotification>() }
    val scope = rememberCoroutineScope()
    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val userId = SupabaseRuntime.store.userId() ?: error("سجّل الدخول أولاً.")
            val rows = SupabaseDataRepository.notifications(userId)
            notifications.clear()
            notifications.addAll(rows.map { row ->
                val kind = row["kind"]?.toString().orEmpty().lowercase()
                val palette = when {
                    kind.contains("cancel") -> Triple("×", Color(0xFFFEE2E2), Color(0xFF991B1B))
                    kind.contains("confirm") || kind.contains("check") -> Triple("✓", Color(0xFFDCFCE7), Color(0xFF166534))
                    kind.contains("finance") -> Triple("ج.م", Color(0xFFCCFBF1), Color(0xFF0F766E))
                    else -> Triple("▣", Color(0xFFE0F2FE), Color(0xFF075985))
                }
                val createdAt = row["created_at"]?.toString().orEmpty()
                ClinicNotification(
                    id = row["id"]?.toString().orEmpty(),
                    title = row["title"]?.toString().orEmpty(),
                    message = row["message"]?.toString().orEmpty(),
                    time = relativeNotificationTime(createdAt),
                    symbol = palette.first,
                    iconBackground = palette.second,
                    iconColor = palette.third,
                    unread = row["is_read"] != true,
                    highlighted = row["is_read"] != true
                )
            })
        }.onFailure { loadError = it.message ?: "تعذر تحميل الإشعارات." }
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
                            scope.launch {
                                try {
                                    val userId = SupabaseRuntime.store.userId() ?: error("سجّل الدخول أولاً.")
                                    SupabaseDataRepository.update("account_notifications",
                                        mapOf("recipient_id" to "eq." + userId), mapOf("is_read" to true))
                                    notifications.indices.forEach { index ->
                                        notifications[index] = notifications[index].copy(unread = false)
                                    }
                                } catch (error: Exception) {
                                    loadError = error.message ?: "تعذر تحديث الإشعارات."
                                }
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
            loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (notifications.isEmpty() && loadError == null) Text("لا توجد إشعارات حالياً.")
            notifications.forEach { notification ->
                NotificationCard(
                    notification = notification,
                    onClick = {
                        scope.launch {
                            try {
                                SupabaseDataRepository.markNotificationRead(notification.id)
                                val index = notifications.indexOfFirst { it.id == notification.id }
                                if (index >= 0) notifications[index] = notifications[index].copy(unread = false)
                            } catch (error: Exception) {
                                loadError = error.message ?: "تعذر تحديث الإشعار."
                            }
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
