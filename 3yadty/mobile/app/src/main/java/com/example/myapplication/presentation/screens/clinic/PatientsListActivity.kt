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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicPatient
import com.example.myapplication.data.repository.ClinicPatientsMockRepository
import com.example.myapplication.ui.theme.MyApplicationTheme

class PatientsListActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                PatientsListScreen(
                    onBack = { finish() },
                    onPatientClick = { patient ->
                        startActivity(Intent(this, PatientDetailsActivity::class.java).apply {
                            putExtra("patient_id", patient.patientId)
                        })
                    }
                )
            }
        }
    }
}

@Composable
private fun PatientsListScreen(onBack: () -> Unit, onPatientClick: (ClinicPatient) -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("الكل") }
    var showFilterDialog by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        runCatching { ClinicPatientsMockRepository.refreshFromSupabase() }
            .onFailure { Toast.makeText(context, it.message ?: "تعذر تحميل المرضى", Toast.LENGTH_LONG).show() }
    }
    val searchedPatients = ClinicPatientsMockRepository.searchPatients(searchQuery)
    val patients = ClinicPatientsMockRepository.filterPatients(searchedPatients, selectedFilter)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconButton(onClick = onBack) {
                                Text("→", style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface)
                            }
                            Text("قائمة المرضى", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(50)) {
                            Text("${ClinicPatientsMockRepository.patients.size} مرضى",
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchQuery, onValueChange = { searchQuery = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("ابحث بالاسم أو الهاتف أو البريد...") },
                            leadingIcon = { Text("⌕", style = MaterialTheme.typography.headlineSmall) },
                            singleLine = true, shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedButton(
                            onClick = { showFilterDialog = true },
                            modifier = Modifier.size(54.dp),
                            contentPadding = PaddingValues(0.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("☷", style = MaterialTheme.typography.titleLarge) }
                    }
                    if (selectedFilter != "الكل") {
                        AssistChip(onClick = { selectedFilter = "الكل" }, label = { Text("إزالة فلتر: $selectedFilter") })
                    }
                }
            }
        }
    ) { padding ->
        if (patients.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("لا توجد نتائج", style = MaterialTheme.typography.titleMedium)
                    Text("جرّب البحث أو غيّر الفلتر",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(patients, key = { it.patientId }) { patient ->
                    PatientListCard(patient) { onPatientClick(patient) }
                }
            }
        }
    }

    if (showFilterDialog) {
        AlertDialog(
            onDismissRequest = { showFilterDialog = false },
            title = { Text("تصفية قائمة المرضى") },
            text = {
                Column {
                    listOf("الكل", "زيارات متعددة", "مرضى جدد").forEach { filter ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedFilter == filter, onClick = { selectedFilter = filter })
                            Text(when (filter) {
                                "زيارات متعددة" -> "زيارات متعددة (5 زيارات أو أكثر)"
                                "مرضى جدد" -> "مرضى جدد (زيارة واحدة)"
                                else -> "كل المرضى"
                            })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFilterDialog = false }) { Text("تطبيق") } },
            dismissButton = {
                TextButton(onClick = { selectedFilter = "الكل"; showFilterDialog = false }) { Text("إلغاء الفلتر") }
            }
        )
    }
}

@Composable
private fun PatientListCard(patient: ClinicPatient, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(Modifier.size(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    Text(patient.initials, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.titleSmall)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(patient.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text("${patient.phone}  •  ${patient.totalVisits} زيارات",
                    color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                Text("آخر زيارة: ${patient.lastVisitDate}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = onClick) { Text("التفاصيل") }
        }
    }
}
