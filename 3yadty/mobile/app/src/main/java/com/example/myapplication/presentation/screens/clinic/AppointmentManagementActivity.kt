package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import android.widget.Toast
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.compose.LifecycleResumeEffect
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
    val tabs = listOf("اليوم", "القادمة", "المكتملة", "الملغاة", "السابقة")
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchText by remember { mutableStateOf("") }
    var showFilterDialog by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("الكل") }
    var selectedSource by remember { mutableStateOf("الكل") }
    var selectedAppointment by remember { mutableStateOf<ClinicAppointment?>(null) }
    var appointmentToCancel by remember { mutableStateOf<ClinicAppointment?>(null) }

    val appointments = ClinicAppointmentsMockRepository.appointments
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val actions = rememberAppointmentActions()
    LifecycleResumeEffect(Unit) {
        val job = scope.launch {
            try { ClinicAppointmentsMockRepository.refreshFromSupabase() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(context, "تعذر تحديث الحجوزات", Toast.LENGTH_LONG).show() }
        }
        onPauseOrDispose { job.cancel() }
    }

    val filteredAppointments = appointments.filter { appointment ->
        val matchesTab = appointment.category == tabs[selectedTab]
        val matchesSearch = appointment.patientName.contains(searchText.trim(), ignoreCase = true) ||
            appointment.phone.contains(searchText.trim()) || appointment.reference.contains(searchText.trim(), true)
        val matchesSource = selectedSource == "الكل" || appointment.source == selectedSource
        (if (date.isBlank() && status == "الكل") matchesTab else true) && matchesSearch && matchesSource &&
            (date.isBlank() || appointment.appointmentDate == date.trim()) && (status == "الكل" || appointment.status == status)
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
                        placeholder = { Text("الاسم أو الهاتف أو المرجع") },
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

                if (date.isNotBlank() || status != "الكل") {
                    TextButton(onClick = { date = ""; status = "الكل" }) { Text("كل الفئات • $date • $status  ×") }
                } else ScrollableTabRow(edgePadding = 0.dp,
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
                            enabled = !actions.busy,
                            onCheckIn = { actions.applyChange(appointment.reference, "checked_in") },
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(date, { date = it }, label = { Text("تاريخ الزيارة YYYY-MM-DD") }, singleLine = true)
                    Text("الحالة")
                    (listOf("الكل") + AppointmentStatus.values().map { it.label }).forEach { label ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(status == label, { status = label })
                            Text(label)
                        }
                    }
                    Text("المصدر")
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
                    date = ""
                    status = "الكل"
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

    appointmentToCancel?.let { a ->
        com.example.myapplication.presentation.components.CancelBookingDialog(
            a.patientName + " • " + a.appointmentDate + " • " + a.time + "\n" + a.reference,
            true, { appointmentToCancel = null }) { actions.applyChange(a.reference, "cancelled", it) }
    }
}

@Composable
private fun AppointmentCard(
    appointment: ClinicAppointment,
    enabled: Boolean,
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
                    Text(appointment.appointmentDate + " • " + appointment.reference, style = MaterialTheme.typography.labelSmall)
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
                if (appointment.canArrive) Button(
                    enabled = enabled, onClick = onCheckIn,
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
                if (appointment.canCancel) OutlinedButton(
                    enabled = enabled, onClick = onCancel,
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

internal class AppointmentActions(private val scope: kotlinx.coroutines.CoroutineScope, private val context: android.content.Context) {
    var busy by mutableStateOf(false)
        private set

    fun applyChange(reference: String, action: String, reason: String? = null) {
        if (busy) return
        busy = true
        scope.launch {
            var saved = false
            try {
                try {
                    if (action == "cancelled") SupabaseDataRepository.cancelBooking(reference, reason)
                    else SupabaseDataRepository.changeBookingStatus(reference, action)
                    saved = true
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, (e as? com.example.myapplication.data.repository.SupabaseDataException)?.message
                        ?: "لم يتأكد الحفظ، راجع الحالة بعد التحديث", Toast.LENGTH_LONG).show()
                }
                ClinicAppointmentsMockRepository.refreshFromSupabase()
                busy = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, if (saved) "تم الحفظ، أعد فتح القائمة لتحديثها"
                    else "تعذر تأكيد النتيجة، أعد فتح القائمة", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
internal fun rememberAppointmentActions(): AppointmentActions {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) { AppointmentActions(scope, context) }
}
