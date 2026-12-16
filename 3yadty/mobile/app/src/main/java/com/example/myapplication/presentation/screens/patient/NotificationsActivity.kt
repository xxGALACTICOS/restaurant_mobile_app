package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.domain.models.*
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.patient.NotificationsViewModel
import com.example.myapplication.ui.theme.*

class NotificationsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MyApplicationTheme { NotificationsScreen(onBack = { finish() }) } }
    }
}

@Composable
fun NotificationsScreen(onBack: () -> Unit, vm: NotificationsViewModel = viewModel()) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface {
                Column(Modifier.statusBarsPadding()) {
                    AppTopBar("الإشعارات", onBack = onBack, actions = {
                        TextButton(onClick = vm::markAllRead,
                            enabled = !vm.loading && vm.items.any { !it.isRead }) {
                            Text("تحديد الكل كمقروء")
                        }
                    })
                }
            }
        }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            item { AppBadge("إشعارات تجريبية") }
            if (vm.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            vm.error?.let { message ->
                item {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = vm::refresh) { Text("إعادة المحاولة") }
                }
            }
            if (vm.items.isEmpty() && !vm.loading && vm.error == null) {
                item { Text("لا توجد إشعارات حالياً") }
            }
            items(vm.items, key = { it.id }) { notification ->
                NotificationCard(notification) {
                    if (!notification.isRead) vm.markRead(notification.id)
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(notification: PatientNotification, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val icon = when (notification.type) {
        NotificationType.TurnApproaching -> Icons.Outlined.NotificationsActive
        NotificationType.QueueChanged -> Icons.Outlined.SwapVert
        NotificationType.Confirmed -> Icons.Outlined.CheckCircle
        NotificationType.Delayed -> Icons.Outlined.Schedule
        NotificationType.Cancelled -> Icons.Outlined.Cancel
        NotificationType.Reminder -> Icons.Outlined.CalendarMonth
    }
    val iconColor = when (notification.type) {
        NotificationType.Confirmed -> Success
        NotificationType.Delayed, NotificationType.TurnApproaching -> Warning
        NotificationType.Cancelled -> colors.error
        else -> colors.primary
    }
    AppCard(Modifier.fillMaxWidth(), selected = !notification.isRead, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small), verticalAlignment = Alignment.Top) {
            Surface(Modifier.size(40.dp), shape = MaterialTheme.shapes.medium,
                color = if (notification.isRead) colors.surfaceContainer else colors.surface) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = iconColor) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.ExtraSmall)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(notification.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (!notification.isRead) Box(Modifier.size(9.dp).background(colors.primary, CircleShape))
                }
                Text(notification.message, style = MaterialTheme.typography.bodyMedium)
                Text(notification.timeLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
