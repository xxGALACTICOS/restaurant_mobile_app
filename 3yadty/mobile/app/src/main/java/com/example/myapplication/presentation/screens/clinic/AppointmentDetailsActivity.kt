package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.repository.AppointmentSource
import com.example.myapplication.data.repository.AppointmentStatus
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicAppointment
import com.example.myapplication.data.repository.ClinicAppointmentsMockRepository
import com.example.myapplication.ui.theme.MyApplicationTheme

class AppointmentDetailsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appointmentId = intent.getStringExtra("appointment_id").orEmpty()
        val legacyPhone = intent.getStringExtra("appointment_phone").orEmpty()
        setContent {
            MyApplicationTheme {
                var refresh by remember { mutableIntStateOf(0) }
                val appointment = ClinicAppointmentsMockRepository.findById(appointmentId)
                    ?: ClinicAppointmentsMockRepository.findByPhone(legacyPhone)
                if (appointment == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("لم يتم العثور على الموعد")
                    }
                } else {
                    AppointmentDetailsScreen(
                        appointment = appointment,
                        onBack = { finish() },
                        onCall = {
                            if (appointment.phone.matches(Regex("01[0125][0-9]{8}"))) {
                                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + appointment.phone)))
                            } else {
                                Toast.makeText(this, "رقم هاتف المريض غير مسجل.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onReminder = {
                            Toast.makeText(this, "خدمة التذكيرات غير مهيأة حالياً.", Toast.LENGTH_SHORT).show()
                        },
                        onCheckIn = {
                            lifecycleScope.launch {
                                try {
                                    SupabaseDataRepository.changeBookingStatus(appointment.reference, "checked_in")
                                    ClinicAppointmentsMockRepository.refreshFromSupabase()
                                    refresh++
                                } catch (error: Exception) {
                                    Toast.makeText(this@AppointmentDetailsActivity, error.message ?: "Unable to check in appointment.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onCancel = {
                            lifecycleScope.launch {
                                try {
                                    SupabaseDataRepository.changeBookingStatus(appointment.reference, "cancelled")
                                    ClinicAppointmentsMockRepository.refreshFromSupabase()
                                    refresh++
                                } catch (error: Exception) {
                                    Toast.makeText(this@AppointmentDetailsActivity, error.message ?: "Unable to cancel appointment.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        refreshKey = refresh,
                        onEdit = {
                            startActivity(Intent(this, AddManualAppointmentActivity::class.java)
                                .putExtra("edit_appointment_id", appointment.appointmentId))
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppointmentDetailsScreen(
    appointment: ClinicAppointment,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onReminder: () -> Unit,
    onCheckIn: () -> Unit,
    onCancel: () -> Unit,
    onEdit: () -> Unit,
    refreshKey: Int
) {
    var showCancelDialog by remember { mutableStateOf(false) }
    val current = appointment
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                    }
                    Text("تفاصيل الموعد #CC-${current.queueNumber}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    StatusBadge(current.status)
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(48.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(current.patientName.firstOrNull()?.toString() ?: "م", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(current.patientName, style = MaterialTheme.typography.titleMedium)
                        Text(current.phone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onCall) {
                        Icon(Icons.Outlined.Call, contentDescription = "اتصال بالمريض", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    DetailRow("موعد الزيارة", listOf(current.appointmentDate, current.time).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { current.time })
                    DetailRow("نوع الحجز", if (current.sourceCode == AppointmentSource.DIRECT.code) "حجز يدوي من العيادة" else "حجز عبر تطبيق المريض")
                    DetailRow("رقم الدور", "#${current.queueNumber}")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow("سعر الكشف", if (current.price.isBlank()) "غير محدد" else "${current.price} ج.م")
                    DetailRow("حالة الموعد", current.status)
                    if (current.notes.isNotBlank()) DetailRow("ملاحظات", current.notes)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("سجل حالة الموعد", style = MaterialTheme.typography.titleMedium)
                    TimelineItem("تم إنشاء الحجز", true, "تم تسجيل بيانات الموعد")
                    TimelineItem("تأكيد بيانات الحجز", current.status != AppointmentStatus.CANCELLED.label, "مصدر الحجز: ${current.source}")
                    TimelineItem(
                        when (current.status) {
                            AppointmentStatus.CHECKED_IN.label, AppointmentStatus.IN_PROGRESS.label, AppointmentStatus.COMPLETED.label -> "تم تسجيل حضور المريض"
                            AppointmentStatus.CANCELLED.label -> "تم إلغاء الموعد"
                            else -> "في انتظار حضور المريض"
                        },
                        current.status in listOf(
                            AppointmentStatus.CHECKED_IN.label,
                            AppointmentStatus.IN_PROGRESS.label,
                            AppointmentStatus.COMPLETED.label,
                            AppointmentStatus.CANCELLED.label
                        ),
                        current.status
                    )
                }
            }

            Text("إجراءات الموعد", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onReminder, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("إرسال تذكير")
                }
                Button(
                    onClick = onCheckIn,
                    modifier = Modifier.weight(1f),
                    enabled = current.status == AppointmentStatus.PENDING.label || current.status == AppointmentStatus.CONFIRMED.label,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("تسجيل حضور") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("تعديل الموعد")
                }
                OutlinedButton(
                    onClick = { showCancelDialog = true },
                    modifier = Modifier.weight(1f),
                    enabled = current.status == AppointmentStatus.PENDING.label || current.status == AppointmentStatus.CONFIRMED.label || current.status == AppointmentStatus.CHECKED_IN.label,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("إلغاء الحجز") }
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("إلغاء الحجز") },
            text = { Text("هل تريد إلغاء موعد ${current.patientName}؟") },
            confirmButton = {
                TextButton(onClick = { onCancel(); showCancelDialog = false }) {
                    Text("تأكيد الإلغاء", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) { Text("رجوع") }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun TimelineItem(title: String, completed: Boolean, subtitle: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = CircleShape, color = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(12.dp)) {}
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val color = when (status) {
        "تم تسجيل الحضور", "مكتمل" -> MaterialTheme.colorScheme.tertiaryContainer
        "ملغي" -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val textColor = when (status) {
        "ملغي" -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(color = color, shape = RoundedCornerShape(50)) {
        Text(status, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = textColor, style = MaterialTheme.typography.labelSmall)
    }
}
