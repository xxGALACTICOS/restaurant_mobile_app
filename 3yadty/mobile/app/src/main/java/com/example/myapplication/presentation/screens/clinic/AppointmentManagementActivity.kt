package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.presentation.components.AppBadge
import com.example.myapplication.presentation.components.BadgeTone
import com.example.myapplication.ui.theme.MyApplicationTheme

private data class ClinicAppointment(
    val patientName: String,
    val phone: String,
    val time: String,
    val queueNumber: Int,
    val source: String,
    val category: String,
    val status: String
)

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
                    onPlaceholder = { destination ->
                        Toast.makeText(this, "سيتم تنفيذ شاشة $destination لاحقاً", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

@Composable
private fun AppointmentManagementScreen(
    onBack: () -> Unit,
    onOpenDashboard: () -> Unit,
    onPlaceholder: (String) -> Unit
) {
    val tabs = listOf("اليوم", "القادمة", "المكتملة", "الملغاة")
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchText by remember { mutableStateOf("") }
    var showFilterDialog by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf("الكل") }
    var selectedAppointment by remember { mutableStateOf<ClinicAppointment?>(null) }
    var appointmentToCancel by remember { mutableStateOf<ClinicAppointment?>(null) }

    val appointments = remember {
        mutableStateListOf(
            ClinicAppointment("نورهان السيد", "01098765432", "02:45 م", 9, "حجز تطبيق", "اليوم", "حجز تطبيق"),
            ClinicAppointment("كريم مصطفى", "01122334455", "03:00 م", 10, "حجز مباشر", "اليوم", "حجز مباشر"),
            ClinicAppointment("أحمد محمود علي", "01012345678", "03:30 م", 12, "حجز تطبيق", "اليوم", "مؤكد"),
            ClinicAppointment("هالة محمد", "01055556666", "10:00 ص", 13, "حجز تطبيق", "القادمة", "حجز تطبيق"),
            ClinicAppointment("محمد سمير", "01234567890", "01:30 م", 7, "حجز مباشر", "المكتملة", "مكتمل"),
            ClinicAppointment("منى عادل", "01111112222", "04:00 م", 14, "حجز تطبيق", "الملغاة", "ملغي")
        )
    }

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
                    onClick = { onPlaceholder("إدارة الانتظار") },
                    icon = { Text("♟", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("الانتظار") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onPlaceholder("المالية") },
                    icon = { Text("▣", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("المالية") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onPlaceholder("المزيد") },
                    icon = { Text("☰", style = MaterialTheme.typography.titleLarge) },
                    label = { Text("المزيد") }
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onPlaceholder("إضافة موعد") },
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
                        "اليوم 16 ديسمبر",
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
                    items(filteredAppointments, key = { it.phone }) { appointment ->
                        AppointmentCard(
                            appointment = appointment,
                            onCheckIn = {
                                val index = appointments.indexOfFirst { it.phone == appointment.phone }
                                if (index >= 0) {
                                    appointments[index] = appointments[index].copy(status = "تم تسجيل الحضور")
                                }
                            },
                            onDetails = { selectedAppointment = appointment },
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
            text = { Text("هل تريد إلغاء حجز ${appointment.patientName}؟") },
            confirmButton = {
                TextButton(onClick = {
                    val index = appointments.indexOfFirst { it.phone == appointment.phone }
                    if (index >= 0) {
                        appointments[index] = appointments[index].copy(category = "الملغاة", status = "ملغي")
                    }
                    appointmentToCancel = null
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
        "حجز تطبيق", "مكتمل", "تم تسجيل الحضور" -> BadgeTone.Success
        "حجز مباشر" -> BadgeTone.Warning
        "ملغي" -> BadgeTone.Neutral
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
