package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicPatient
import com.example.myapplication.data.repository.ClinicPatientsMockRepository
import com.example.myapplication.ui.theme.MyApplicationTheme

@OptIn(ExperimentalMaterial3Api::class)
class PatientDetailsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val patientId = intent.getStringExtra("patient_id").orEmpty()
        val patient = ClinicPatientsMockRepository.findById(patientId)
        setContent {
            MyApplicationTheme {
                if (patient == null) {
                    Scaffold(topBar = {
                        TopAppBar(
                            title = { Text("تفاصيل المريض") },
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                                }
                            }
                        )
                    }) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                            Text("لم يتم العثور على بيانات المريض")
                        }
                    }
                } else {
                    PatientDetailsScreen(
                        patient = patient,
                        onBack = { finish() },
                        onCall = {
                            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${patient.phone}")))
                        },
                        onEmail = {
                            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${patient.email}")))
                        },
                        onAddAppointment = {
                            startActivity(
                                Intent(this, AddManualAppointmentActivity::class.java).apply {
                                    putExtra("patient_name", patient.fullName)
                                    putExtra("patient_phone", patient.phone)
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatientDetailsScreen(
    patient: ClinicPatient,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onEmail: () -> Unit,
    onAddAppointment: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("ملف المريض الإداري", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp
            ) {
                Button(
                    onClick = onAddAppointment,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("＋  إضافة موعد للمريض", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(Modifier.size(54.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(patient.initials, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(patient.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(patient.phone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (patient.email.isNotBlank()) {
                                Text(patient.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCall, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Call, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("اتصال")
                        }
                        OutlinedButton(onClick = onEmail, modifier = Modifier.weight(1f), enabled = patient.email.isNotBlank()) {
                            Icon(Icons.Outlined.Email, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("البريد")
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PatientStatCard("إجمالي الزيارات", "${patient.totalVisits} زيارة", Modifier.weight(1f))
                PatientStatCard("آخر زيارة", patient.lastVisitDate, Modifier.weight(1f))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("سجل المواعيد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (patient.visits.isEmpty()) {
                        Text("لا يوجد سجل مواعيد لهذا المريض", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        patient.visits.forEachIndexed { index, visit ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(visit.title, style = MaterialTheme.typography.titleSmall)
                                    Text("${visit.date} • ${visit.time}", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                PatientStatus(visit.status)
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("سجل المدفوعات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (patient.payments.isEmpty()) {
                        Text("لا توجد مدفوعات مسجلة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        patient.payments.forEachIndexed { index, payment ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(payment.title, style = MaterialTheme.typography.titleSmall)
                                    Text("${payment.date} • ${payment.method}", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${payment.amount} ج.م", color = Color(0xFF166534), fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientStatCard(title: String, value: String, modifier: Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PatientStatus(status: String) {
    val normalized = status.trim().lowercase()
    val label = when (normalized) {
        "completed", "مكتمل" -> "مكتمل"
        "checked_in", "تم تسجيل الحضور" -> "تم تسجيل الحضور"
        "in_progress", "جاري الكشف" -> "جاري الكشف"
        "confirmed", "مؤكد" -> "مؤكد"
        "pending", "في الانتظار" -> "في الانتظار"
        "skipped", "تم تخطي الدور" -> "تم تخطي الدور"
        "cancelled", "ملغي" -> "ملغي"
        else -> status.ifBlank { "في الانتظار" }
    }
    val (background, foreground) = when (label) {
        "مكتمل", "تم تسجيل الحضور", "مؤكد" -> Color(0xFFDCFCE7) to Color(0xFF166534)
        "ملغي" -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
        else -> Color(0xFFFEF3C7) to Color(0xFF92400E)
    }
    Surface(color = background, shape = RoundedCornerShape(50)) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = foreground,
            style = MaterialTheme.typography.labelSmall)
    }
}
