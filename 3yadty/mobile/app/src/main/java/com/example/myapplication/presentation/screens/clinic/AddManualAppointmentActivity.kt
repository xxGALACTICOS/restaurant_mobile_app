package com.example.myapplication.presentation.screens.clinic

import android.app.DatePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicAppointmentsMockRepository
import com.example.myapplication.data.repository.ClinicWorkingHoursMockRepository
import com.example.myapplication.ui.theme.MyApplicationTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class MockPatient(
    val name: String,
    val phone: String
)

class AddManualAppointmentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appointmentId = intent.getStringExtra("edit_appointment_id")
        val existingAppointment = appointmentId?.let { ClinicAppointmentsMockRepository.findById(it) }
        setContent {
            MyApplicationTheme {
                AddManualAppointmentScreen(
                    appointmentId = existingAppointment?.appointmentId,
                    initialPatientName = existingAppointment?.patientName ?: intent.getStringExtra("patient_name").orEmpty(),
                    initialPhone = existingAppointment?.phone ?: intent.getStringExtra("patient_phone").orEmpty(),
                    initialDate = existingAppointment?.appointmentDate.orEmpty(),
                    initialPeriod = existingAppointment?.time.orEmpty(),
                    initialPrice = existingAppointment?.price.orEmpty(),
                    initialNotes = existingAppointment?.notes.orEmpty(),
                    onBack = { finish() },
                    onSave = { id, name, phone, date, period, price, notes, isToday ->
                        val error = ClinicWorkingHoursMockRepository.validateBooking(this, date, period, id)
                        if (error != null) {
                            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                        } else if (id != null) {
                            ClinicAppointmentsMockRepository.updateAppointment(id, name, phone, date, period, price, notes)
                            Toast.makeText(this, "تم تعديل الموعد بنجاح", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            ClinicAppointmentsMockRepository.addManualAppointment(name, phone, date, period, price, notes, isToday)
                            Toast.makeText(this, "تمت إضافة الموعد بنجاح", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    },
                    onPickDate = { currentDate, onDateSelected ->
                        val calendar = Calendar.getInstance()
                        val parts = currentDate.split("-")
                        if (parts.size == 3) {
                            calendar.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt())
                        }
                        DatePickerDialog(
                            this,
                            { _, year, month, day ->
                                onDateSelected(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH)
                        ).apply {
                            datePicker.minDate = System.currentTimeMillis() - 1000
                        }.show()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddManualAppointmentScreen(
    appointmentId: String?,
    initialPatientName: String,
    initialPhone: String,
    initialDate: String,
    initialPeriod: String,
    initialPrice: String,
    initialNotes: String,
    onBack: () -> Unit,
    onSave: (String?, String, String, String, String, String, String, Boolean) -> Unit,
    onPickDate: (String, (String) -> Unit) -> Unit
) {
    val patients = remember {
        listOf(
            MockPatient("كريم مصطفى", "01122334455"),
            MockPatient("نورهان السيد", "01098765432"),
            MockPatient("أحمد محمود علي", "01012345678"),
            MockPatient("هالة محمد", "01055556666")
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var patientName by remember { mutableStateOf(initialPatientName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var appointmentDate by remember {
        mutableStateOf(initialDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time) })
    }
    var price by remember { mutableStateOf(initialPrice.ifBlank { "300" }) }
    var selectedPeriod by remember { mutableStateOf(initialPeriod.ifBlank { "الفترة المسائية (02:00 م – 06:00 م)" }) }
    var periodExpanded by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(initialNotes) }
    var patientError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var priceError by remember { mutableStateOf<String?>(null) }

    val filteredPatients = patients.filter {
        searchQuery.isNotBlank() &&
            (it.name.contains(searchQuery.trim(), true) || it.phone.contains(searchQuery.trim()))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                tonalElevation = 2.dp
            ) {
                Button(
                    onClick = {
                        patientError = if (patientName.isBlank()) "أدخل اسم المريض" else null
                        phoneError = if (!phone.matches(Regex("01[0125][0-9]{8}"))) "أدخل رقم هاتف صحيحاً" else null
                        priceError = if (price.toDoubleOrNull() == null || price.toDouble() < 0) "أدخل سعر كشف صحيحاً" else null
                        if (patientError == null && phoneError == null && priceError == null) {
                            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)
                            onSave(appointmentId, patientName.trim(), phone.trim(), appointmentDate, selectedPeriod, price, notes.trim(), appointmentDate == today)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (appointmentId == null) "إضافة الموعد" else "حفظ التعديلات", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                }
                Column {
                    Text(if (appointmentId == null) "إضافة موعد يدوي" else "تعديل الموعد", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "للحجز الهاتفي أو الحضور المباشر للعيادة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("بحث عن مريض مسجل", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("ابحث بالاسم أو رقم الهاتف...") },
                            leadingIcon = { Icon(Icons.Outlined.PersonSearch, contentDescription = null) },
                            shape = RoundedCornerShape(12.dp)
                        )
                        filteredPatients.forEach { patient ->
                            TextButton(
                                onClick = {
                                    patientName = patient.name
                                    phone = patient.phone
                                    searchQuery = patient.name
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(patient.name, modifier = Modifier.fillMaxWidth())
                                    Text(patient.phone, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = patientName,
                            onValueChange = { patientName = it; patientError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("اسم المريض") },
                            placeholder = { Text("مثال: كريم مصطفى") },
                            singleLine = true,
                            isError = patientError != null,
                            supportingText = { patientError?.let { Text(it) } },
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it; phoneError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("رقم الهاتف") },
                            placeholder = { Text("01122334455") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            isError = phoneError != null,
                            supportingText = { phoneError?.let { Text(it) } },
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text("تاريخ الموعد", style = MaterialTheme.typography.labelMedium)
                                OutlinedButton(
                                    onClick = { onPickDate(appointmentDate) { appointmentDate = it } },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(appointmentDate, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                OutlinedTextField(
                                    value = price,
                                    onValueChange = { price = it; priceError = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("سعر الكشف (ج.م)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    isError = priceError != null,
                                    supportingText = { priceError?.let { Text(it) } },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        Column {
                            Text("فترة الحجز", style = MaterialTheme.typography.labelMedium)
                            ExposedDropdownMenuBox(
                                expanded = periodExpanded,
                                onExpandedChange = { periodExpanded = !periodExpanded }
                            ) {
                                OutlinedTextField(
                                    value = selectedPeriod,
                                    onValueChange = {},
                                    readOnly = true,
                                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = periodExpanded) },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                ExposedDropdownMenu(
                                    expanded = periodExpanded,
                                    onDismissRequest = { periodExpanded = false }
                                ) {
                                    listOf(
                                        "الفترة المسائية (02:00 م – 06:00 م)",
                                        "الفترة الليلية (06:30 م – 10:00 م)"
                                    ).forEach { period ->
                                        DropdownMenuItem(
                                            text = { Text(period) },
                                            onClick = { selectedPeriod = period; periodExpanded = false }
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("ملاحظات إضافية (اختياري)") },
                            placeholder = { Text("حجز تليفوني / استشارة متابعة...") },
                            minLines = 2,
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
