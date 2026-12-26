package com.example.myapplication.presentation.screens.clinic

import com.example.myapplication.core.HoursDisplay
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
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.core.InputValidation

private data class PatientChoice(
    val id: String,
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
                    initialPeriod = existingAppointment?.periodId.orEmpty(),
                    initialPrice = existingAppointment?.price.orEmpty(),
                    initialNotes = existingAppointment?.notes.orEmpty(),
                    onBack = { finish() },
                    onSave = { editId, patientName, phone, date, period, price, notes, selectedId, onComplete ->
                        lifecycleScope.launch {
                            try {
                                SupabaseDataRepository.saveClinicVisit(editId, patientName, phone, date, period, price, notes, selectedId)
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (error: Exception) {
                                val message = if (error is com.example.myapplication.data.repository.SupabaseDataException)
                                    error.message ?: "تعذر حفظ الموعد."
                                else "تعذر التحقق من الحفظ. راجع الحجوزات قبل إعادة المحاولة."
                                onComplete(message)
                                Toast.makeText(this@AddManualAppointmentActivity, message, Toast.LENGTH_LONG).show()
                                return@launch
                            }
                            val message = try {
                                ClinicAppointmentsMockRepository.refreshFromSupabase()
                                "تم حفظ الموعد بنجاح."
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) { "تم حفظ الموعد. حدّث قائمة الحجوزات لعرضه." }
                            Toast.makeText(this@AddManualAppointmentActivity, message, Toast.LENGTH_LONG).show()
                            finish()
                        }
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
    onSave: (String?, String, String, String, String, String, String, String?, (String?) -> Unit) -> Unit
) {
    var patients by remember { mutableStateOf<List<PatientChoice>>(emptyList()) }
    LaunchedEffect(Unit) {
        runCatching {
            com.example.myapplication.data.repository.ClinicPatientsMockRepository.refreshFromSupabase()
            patients = com.example.myapplication.data.repository.ClinicPatientsMockRepository.patients.map { PatientChoice(it.patientId, it.fullName, it.phone) }
        }
    }
    var chosen by remember { mutableStateOf<PatientChoice?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var patientName by remember { mutableStateOf(initialPatientName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var appointmentDate by remember { mutableStateOf(initialDate) }
    var price by remember { mutableStateOf(initialPrice) }
    var selectedPeriod by remember { mutableStateOf(initialPeriod) }
    var dateExpanded by remember { mutableStateOf(false) }
    var windows by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        loading = true
        loadFailed = false
        windows = emptyMap()
        try {
            val available = SupabaseDataRepository.clinicWindows(appointmentId)
            windows = available
            if (appointmentDate.isBlank()) appointmentDate = available.keys.firstOrNull().orEmpty()
            if (selectedPeriod !in available[appointmentDate].orEmpty()) selectedPeriod = ""
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { loadFailed = true }
        finally { loading = false }
    }
    val options = windows[appointmentDate].orEmpty()
    var notes by remember { mutableStateOf(initialNotes) }
    LaunchedEffect(Unit) {
        if (initialPrice.isBlank()) runCatching {
            val clinic = SupabaseDataRepository.clinic(SupabaseDataRepository.currentClinicId())
            if (price.isBlank()) price = clinic?.get("price")?.toString().orEmpty()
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
                            saving = true
                            saveError = null
                            val selectedId = chosen?.takeIf { it.name == patientName.trim() && it.phone == phone.trim() }?.id
                            onSave(appointmentId, patientName.trim(), phone.trim(), appointmentDate, selectedPeriod,
                                price.trim(), notes.trim(), selectedId) { error ->
                                saving = false
                                saveError = error
                                if (error != null) reload++
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !saving && !loading && selectedPeriod in options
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
                                    chosen = patient
                                    patientName = patient.name
                                    phone = patient.phone
                                    searchQuery = ""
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
                                Box {
                                    OutlinedButton(
                                        onClick = { dateExpanded = true },
                                        enabled = !saving && windows.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                                        Text(appointmentDate.ifBlank { "اختر اليوم" })
                                    }
                                    DropdownMenu(dateExpanded, { dateExpanded = false }) {
                                        windows.keys.forEach { date ->
                                            DropdownMenuItem(text = { Text(date) }, onClick = {
                                                if (appointmentDate != date) selectedPeriod = ""
                                                appointmentDate = date
                                                dateError = null
                                                dateExpanded = false
                                                saveError = null
                                            })
                                        }
                                    }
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

                        Text("الفترة بتوقيت القاهرة", style = MaterialTheme.typography.titleMedium)
                        when {
                            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            loadFailed -> Text("تعذر تحميل المواعيد. تحقق من الاتصال.")
                            windows.isEmpty() -> Text("لا توجد مواعيد متاحة. راجع ساعات العمل والإغلاق والحد اليومي.")
                            options.isEmpty() -> Text("اليوم السابق لم يعد متاحًا. اختر يومًا آخر.")
                            else -> {
                                if (appointmentId != null && selectedPeriod.isBlank())
                                    Text("اختر الفترة المناسبة قبل حفظ التعديلات.")
                                options.forEach { period ->
                                    FilterChip(selectedPeriod == period,
                                        { selectedPeriod = period; saveError = null },
                                        enabled = !saving, label = { Text(HoursDisplay.window(period)) })
                                }
                            }
                        }
                        TextButton({ reload++ }, enabled = !loading && !saving) { Text("تحديث المواعيد") }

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
