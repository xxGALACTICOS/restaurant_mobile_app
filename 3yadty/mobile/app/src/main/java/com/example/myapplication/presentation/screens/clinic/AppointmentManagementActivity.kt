package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import android.widget.Toast
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.AppointmentStatus
import com.example.myapplication.data.repository.ClinicAppointment
import com.example.myapplication.data.repository.ClinicAppointmentsMockRepository
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.presentation.components.AppBadge
import com.example.myapplication.presentation.components.BadgeTone
import com.example.myapplication.ui.theme.MyApplicationTheme

class AppointmentManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AppointmentManagementScreen(
                    onBack = { finish() },
                    onOpenDashboard = {
                        startActivity(android.content.Intent(this, ClinicDashboardActivity::class.java))
                        finish()
                    },
                    onOpenQueue = {
                        startActivity(Intent(this, LiveQueueManagementActivity::class.java))
                        finish()
                    },
                    onAddAppointment = {
                        startActivity(Intent(this, AddManualAppointmentActivity::class.java))
                    },
                    onOpenFinance = { startActivity(Intent(this, ClinicFinanceActivity::class.java)); finish() },
                    onOpenMore = { startActivity(Intent(this, ClinicMoreActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
private fun AppointmentManagementScreen(
    onBack: () -> Unit,
    onOpenDashboard: () -> Unit,
    onAddAppointment: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenMore: () -> Unit
) {
    val tabs = listOf("اليوم", "القادمة", "المكتملة", "الملغاة")
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchText by remember { mutableStateOf("") }
    var showFilterDialog by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf("الكل") }
    var selectedAppointment by remember { mutableStateOf<ClinicAppointment?>(null) }
    var appointmentToCancel by remember { mutableStateOf<ClinicAppointment?>(null) }

    val appointments = ClinicAppointmentsMockRepository.appointments
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { ClinicAppointmentsMockRepository.refreshFromSupabase() }.onFailure { Toast.makeText(context, it.message ?: "تعذر تحميل الحجوزات", Toast.LENGTH_LONG).show() } }

    val filteredAppointments = appointments.filter { appointment ->
        val matchesTab = appointment.category == tabs[selectedTab]
        val matchesSearch = appointment.patientName.contains(searchText.trim(), ignoreCase = true) ||
            appointment.phone.contains(searchText.trim())
        val matchesSource = selectedSource == "الكل" || appointment.source == selectedSource
        matchesTab && matchesSearch && matchesSource
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenDashboard,
                    icon = { Text("▦", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("الرئيسية") }
                )
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Text("▤", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("الحجوزات") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenQueue,
                    icon = { Text("♟", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("الانتظار") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenFinance,
                    icon = { Text("▣", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("المالية") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onOpenMore,
                    icon = { Text("☰", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("المزيد") }
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddAppointment,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                    Text("إضافة موعد")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("إدارة الحجوزات", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "اليوم " + java.text.SimpleDateFormat("dd MMMM", java.util.Locale.forLanguageTag("ar-EG")).format(java.util.Date()),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("ابحث باسم المريض أو الهاتف...") },
                        leadingIcon = { Text("⌕") },
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedButton(
                        onClick = { showFilterDialog = true },
                        modifier = Modifier.size(52.dp),
                        contentPadding = PaddingValues(0.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("☷", style = MaterialTheme.typography.titleLarge)
                    }
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(tab, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            if (filteredAppointments.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "لا توجد حجوزات مطابقة",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredAppointments, key = { it.appointmentId }) { appointment ->
                        AppointmentCard(
                            appointment = appointment,
                            onCheckIn = {
                                scope.launch {
                                    try {
                                        SupabaseDataRepository.changeBookingStatus(appointment.reference, "checked_in")
                                        ClinicAppointmentsMockRepository.refreshFromSupabase()
                                    } catch (error: Exception) {
                                        Toast.makeText(context, error.message ?: "Unable to check in appointment.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onDetails = {
                                val intent = Intent(context, AppointmentDetailsActivity::class.java)
                                intent.putExtra("appointment_id", appointment.appointmentId)
                                context.startActivity(intent)
                            },
                            onCancel = { appointmentToCancel = appointment }
                        )
                    }
                }
            }
        }
    }

    if (showFilterDialog) {
        AlertDialog(
            onDismissRequest = { showFilterDialog = false },
            title = { Text("تصفية الحجوزات") },
            text = {
                Column {
                    listOf("الكل", "حجز تطبيق", "حجز مباشر").forEach { source ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedSource == source,
                                onClick = { selectedSource = source }
                            )
                            Text(source)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFilterDialog = false }) { Text("تطبيق") }
            },
            dismissButton = {
                TextButton(onClick = {
                    selectedSource = "الكل"
                    showFilterDialog = false
                }) { Text("إلغاء التصفية") }
            }
        )
    }

    selectedAppointment?.let { appointment ->
        AlertDialog(
            onDismissRequest = { selectedAppointment = null },
            title = { Text("تفاصيل الحجز") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اسم المريض: ${appointment.patientName}")
                    Text("رقم الهاتف: ${appointment.phone}")
                    Text("الوقت: ${appointment.time}")
                    Text("رقم الدور: ${appointment.queueNumber}")
                    Text("مصدر الحجز: ${appointment.source}")
                    Text("الحالة: ${appointment.status}")
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedAppointment = null }) { Text("إغلاق") }
            }
        )
    }

    appointmentToCancel?.let { appointment ->
        AlertDialog(
            onDismissRequest = { appointmentToCancel = null },
            title = { Text("إلغاء الحجز") },
            text = { Text("هل تريد إلغاء هذا الحجز؟") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            SupabaseDataRepository.changeBookingStatus(appointment.reference, "cancelled")
                            ClinicAppointmentsMockRepository.refreshFromSupabase()
                        } catch (error: Exception) {
                            Toast.makeText(context, error.message ?: "Unable to cancel appointment.", Toast.LENGTH_LONG).show()
                        } finally {
                            appointmentToCancel = null
                        }
                    }
                }) { Text("تأكيد الإلغاء", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { appointmentToCancel = null }) { Text("رجوع") }
            }
        )
    }
}

@Composable
private fun AppointmentCard(
    appointment: ClinicAppointment,
    onCheckIn: () -> Unit,
    onDetails: () -> Unit,
    onCancel: () -> Unit
) {
    val badgeTone = when (appointment.status) {
        AppointmentStatus.COMPLETED.label,
        AppointmentStatus.CHECKED_IN.label,
        AppointmentStatus.CONFIRMED.label -> BadgeTone.Success
        AppointmentStatus.PENDING.label,
        AppointmentStatus.IN_PROGRESS.label,
        AppointmentStatus.SKIPPED.label -> BadgeTone.Warning
        AppointmentStatus.CANCELLED.label -> BadgeTone.Neutral
        else -> BadgeTone.Neutral
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(appointment.patientName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${appointment.phone}  •  ${appointment.time}  •  دور #${appointment.queueNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppBadge(appointment.status, tone = badgeTone)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onCheckIn,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(
                        if (appointment.status == "تم تسجيل الحضور") "تم الحضور" else "تسجيل حضور",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = onDetails,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text("التفاصيل", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("إلغاء", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
