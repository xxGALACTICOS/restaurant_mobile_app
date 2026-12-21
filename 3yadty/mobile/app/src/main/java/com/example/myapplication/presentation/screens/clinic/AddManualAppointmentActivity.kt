package com.example.myapplication.presentation.screens.clinic

import android.app.DatePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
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
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.repository.ClinicWorkingHoursMockRepository
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.core.InputValidation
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
        if (appointmentId != null && existingAppointment == null) {
            Toast.makeText(this, "تعذر تحميل بيانات الموعد. حدّث قائمة الحجوزات وحاول مرة أخرى.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContent {
            MyApplicationTheme {
                AddManualAppointmentScreen(
                    appointmentId = existingAppointment?.appointmentId,
                    initialPatientName = existingAppointment?.patientName ?: intent.getStringExtra("patient_name").orEmpty(),
                    initialPhone = existingAppointment?.phone ?: intent.getStringExtra("patient_phone").orEmpty(),
                    initialDate = existingAppointment?.appointmentDate.orEmpty(),
                    initialPeriod = when {
                        existingAppointment?.time.equals("evening", true) || existingAppointment?.time?.startsWith("14") == true ->
                            "الفترة المسائية (02:00 م – 06:00 م)"
                        existingAppointment?.time.equals("night", true) || existingAppointment?.time?.startsWith("18") == true ->
                            "الفترة الليلية (06:30 م – 10:00 م)"
                        else -> existingAppointment?.time.orEmpty()
                    },
                    initialPrice = existingAppointment?.price.orEmpty(),
                    initialNotes = existingAppointment?.notes.orEmpty(),
                    onBack = { finish() },
                    onSave = { editId, patientName, phone, date, period, price, notes, _, onComplete ->
                        lifecycleScope.launch {
                            try {
                                if (editId != null) {
                                    SupabaseDataRepository.updateAppointment(editId, mapOf(
                                        "patient_name" to patientName,
                                        "phone" to phone,
                                        "appointment_date" to date,
                                        "period_id" to if (period.contains("02:00")) "evening" else "night",
                                        "visit_price" to price.toDouble(),
                                        "notes" to notes
                                    ))
                                } else {
                                    val clinicId = SupabaseDataRepository.currentClinicId()
                                    SupabaseDataRepository.createClinicBooking(
                                        clinicId, date, if (period.contains("02:00")) "evening" else "night",
                                        patientName, notes, phone, price.toDouble()
                                    )
                                }
                                ClinicAppointmentsMockRepository.refreshFromSupabase()
                                onComplete(null)
                                Toast.makeText(this@AddManualAppointmentActivity, "تم حفظ الموعد بنجاح.", Toast.LENGTH_SHORT).show()
                                finish()
                            } catch (error: Exception) {
                                val message = error.message ?: "تعذر حفظ الموعد."
                                onComplete(message)
                                Toast.makeText(this@AddManualAppointmentActivity, message, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onPickDate = { currentDate, onDateSelected ->
                        val calendar = Calendar.getInstance()
                        if (InputValidation.isValidIsoDate(currentDate)) {
                            val parsedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(currentDate)
                            if (parsedDate != null) calendar.time = parsedDate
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
    onSave: (String?, String, String, String, String, String, String, Boolean, (String?) -> Unit) -> Unit,
    onPickDate: (String, (String) -> Unit) -> Unit
) {
    var patients by remember { mutableStateOf<List<MockPatient>>(emptyList()) }
    LaunchedEffect(Unit) {
        runCatching {
            com.example.myapplication.data.repository.ClinicPatientsMockRepository.refreshFromSupabase()
            patients = com.example.myapplication.data.repository.ClinicPatientsMockRepository.patients.map { MockPatient(it.fullName, it.phone) }
        }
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
    LaunchedEffect(Unit) {
        if (initialPrice.isBlank()) runCatching {
            val clinic = SupabaseDataRepository.clinic(SupabaseDataRepository.currentClinicId())
            price = clinic?.get("price")?.toString() ?: price
        }
    }
    var patientError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var priceError by remember { mutableStateOf<String?>(null) }
    var notesError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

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
                        if (saving) return@Button
                        patientError = if (!InputValidation.isValidName(patientName, 3, 150)) "أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً)" else null
                        phoneError = if (!InputValidation.isValidEgyptianMobile(phone)) "أدخل رقم هاتف مصري صحيحاً" else null
                        priceError = if (!InputValidation.isValidPositiveAmount(price, 99_999_999.99)) "أدخل سعر كشف أكبر من صفر" else null
                        notesError = if (notes.trim().length > 1000) "الملاحظات يجب ألا تتجاوز 1000 حرف" else null
                        dateError = if (!InputValidation.isValidIsoDate(appointmentDate)) "تاريخ الموعد غير صحيح" else null
                        if (patientError == null && phoneError == null && priceError == null && notesError == null && dateError == null) {
                            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)
                            saving = true
                            saveError = null
                            onSave(appointmentId, patientName.trim(), phone.trim(), appointmentDate, selectedPeriod, price.trim(), notes.trim(), appointmentDate == today) { error ->
                                saving = false
                                saveError = error
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !saving
                ) {
                    Text(if (saving) "جارٍ الحفظ..." else if (appointmentId == null) "إضافة الموعد" else "حفظ التعديلات", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState())
        ) {
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                                    onClick = { onPickDate(appointmentDate) { appointmentDate = it; dateError = null } },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(appointmentDate, style = MaterialTheme.typography.bodySmall)
                                }
                                dateError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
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
                            onValueChange = { notes = it; notesError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("ملاحظات إضافية (اختياري)") },
                            isError = notesError != null,
                            supportingText = { notesError?.let { Text(it) } },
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
