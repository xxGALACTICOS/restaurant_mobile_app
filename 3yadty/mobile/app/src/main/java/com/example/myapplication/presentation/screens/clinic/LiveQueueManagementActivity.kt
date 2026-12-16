package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.presentation.components.AppBadge
import com.example.myapplication.presentation.components.BadgeTone
import com.example.myapplication.ui.theme.MyApplicationTheme

class LiveQueueManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                LiveQueueManagementScreen(
                    onDashboard = { startActivity(Intent(this, ClinicDashboardActivity::class.java)); finish() },
                    onAppointments = { startActivity(Intent(this, AppointmentManagementActivity::class.java)); finish() },
                    onAddAppointment = { startActivity(Intent(this, AddManualAppointmentActivity::class.java)) },
                    onFinance = { startActivity(Intent(this, ClinicFinanceActivity::class.java)); finish() },
                    onMore = { startActivity(Intent(this, ClinicMoreActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
private fun LiveQueueManagementScreen(
    onDashboard: () -> Unit,
    onAppointments: () -> Unit,
    onAddAppointment: () -> Unit,
    onFinance: () -> Unit,
    onMore: () -> Unit
) {
    val currentPatient = ClinicAppointmentsMockRepository.currentQueueAppointment
    val waitingPatients = ClinicAppointmentsMockRepository.waitingQueue
    val context = androidx.compose.ui.platform.LocalContext.current
    val clinicOpen = ClinicStatusMockRepository.isOpen(context)
    var actionPatient by remember { mutableStateOf<ClinicAppointment?>(null) }
    var actionType by remember { mutableStateOf("") }
    var showFinishDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(false, onDashboard, icon = { Text("▦") }, label = { Text("الرئيسية") })
                NavigationBarItem(false, onAppointments, icon = { Text("▤") }, label = { Text("الحجوزات") })
                NavigationBarItem(true, {}, icon = { Text("♟") }, label = { Text("الانتظار") })
                NavigationBarItem(false, onFinance, icon = { Text("▣") }, label = { Text("المالية") })
                NavigationBarItem(false, onMore, icon = { Text("☰") }, label = { Text("المزيد") })
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("إدارة قائمة الانتظار", style = MaterialTheme.typography.titleMedium)
                        AppBadge(if (clinicOpen) "العيادة مفتوحة" else "العيادة مغلقة", tone = if (clinicOpen) BadgeTone.Success else BadgeTone.Warning)
                    }
                    TextButton(onClick = onAddAppointment) { Text("+ موعد") }
                }
            }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QueueStatCard("عدد المنتظرين", waitingPatients.size.toString(), Modifier.weight(1f))
                        QueueStatCard("وقت الانتظار المتوقع", "${waitingPatients.size * 5} دقيقة", Modifier.weight(1f))
                    }
                }
                item {
                    if (currentPatient == null) {
                        EmptyQueueCard("لا يوجد مريض داخل غرفة الطبيب", "قائمة الانتظار جاهزة. يمكنك استدعاء المريض التالي.")
                    } else {
                        CurrentPatientCard(currentPatient, onFinish = { showFinishDialog = true }, onSkip = {
                            ClinicAppointmentsMockRepository.skipCurrentPatient()
                        })
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("قائمة الانتظار", style = MaterialTheme.typography.titleMedium)
                        Text("${waitingPatients.size} مرضى", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (waitingPatients.isEmpty()) {
                    item { EmptyQueueCard("لا يوجد مرضى في قائمة الانتظار", "تم الانتهاء من جميع الأدوار الحالية.") }
                } else {
                    items(waitingPatients, key = { it.appointmentId }) { appointment ->
                        WaitingPatientCard(
                            appointment,
                            onCall = {
                                if (!ClinicAppointmentsMockRepository.startConsultation(appointment.appointmentId)) {
                                    Toast.makeText(context, "يوجد مريض داخل غرفة الطبيب بالفعل", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onPostpone = { actionPatient = appointment; actionType = "postpone" },
                            onSkip = { actionPatient = appointment; actionType = "skip" }
                        )
                    }
                }
            }
        }
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("إنهاء الكشف") },
            text = { Text("هل انتهى الكشف للمريض ${currentPatient?.patientName}؟ سيتم استدعاء المريض التالي تلقائياً.") },
            confirmButton = {
                TextButton(onClick = { ClinicAppointmentsMockRepository.finishCurrentConsultation(); showFinishDialog = false }) {
                    Text("إنهاء الكشف")
                }
            },
            dismissButton = { TextButton(onClick = { showFinishDialog = false }) { Text("رجوع") } }
        )
    }

    actionPatient?.let { appointment ->
        val postpone = actionType == "postpone"
        AlertDialog(
            onDismissRequest = { actionPatient = null },
            title = { Text(if (postpone) "تأجيل الدور" else "تخطي الدور") },
            text = { Text(if (postpone) "هل تريد نقل ${appointment.patientName} إلى نهاية قائمة الانتظار؟"
                else "هل تريد تخطي دور ${appointment.patientName}؟") },
            confirmButton = {
                TextButton(onClick = {
                    if (postpone) ClinicAppointmentsMockRepository.postponePatient(appointment.appointmentId)
                    else ClinicAppointmentsMockRepository.skipPatient(appointment.appointmentId)
                    actionPatient = null
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { actionPatient = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun QueueStatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun CurrentPatientCard(appointment: ClinicAppointment, onFinish: () -> Unit, onSkip: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("المريض الحالي", color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelLarge)
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(50)) {
                    Text("دور #${appointment.queueNumber}", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(appointment.patientName, style = MaterialTheme.typography.titleLarge)
                    Text("${appointment.phone} • ${appointment.time}", color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall)
                }
                AppBadge("جاري الكشف", tone = BadgeTone.Success)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onFinish, Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("إنهاء الكشف") }
                OutlinedButton(onClick = onSkip, Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("تخطي الدور") }
            }
        }
    }
}

@Composable
private fun WaitingPatientCard(
    appointment: ClinicAppointment, onCall: () -> Unit, onPostpone: () -> Unit, onSkip: () -> Unit
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(appointment.queueNumber.toString(), color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Column {
                        Text(appointment.patientName, style = MaterialTheme.typography.titleSmall)
                        Text("${appointment.phone} • ${appointment.time}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                AppBadge("في الانتظار", tone = BadgeTone.Warning)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onCall, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                    Text("استدعاء", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = onPostpone, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                    Text("تأجيل", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = onSkip, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("تخطي", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun EmptyQueueCard(title: String, message: String) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text("♟", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
    }
}
