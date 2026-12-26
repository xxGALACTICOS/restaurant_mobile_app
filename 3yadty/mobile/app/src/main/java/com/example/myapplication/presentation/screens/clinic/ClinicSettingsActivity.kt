package com.example.myapplication.presentation.screens.clinic

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.remote.SupabaseRuntime
import kotlinx.coroutines.launch
import com.example.myapplication.presentation.screens.auth.ClinicMapPickerDialog
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.core.InputValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SettingsPrimary = Color(0xFF0D9488)
private val SettingsBackground = Color(0xFFF6F8FC)
private val SettingsBorder = Color(0xFFE2E8F0)
private val SettingsMuted = Color(0xFF64748B)

class ClinicSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicSettingsScreen(
                    onBack = { finish() },
                    onSaved = { finish() }
                )
            }
        }
    }
}

@Composable
private fun ClinicSettingsScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clinicId by remember { mutableStateOf<Long?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var clinicName by remember { mutableStateOf("") }
    var doctorName by remember { mutableStateOf("") }
    var specialization by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var penalty by remember { mutableStateOf("5") }
    var penaltyError by remember { mutableStateOf<String?>(null) }
    var duration by remember { mutableStateOf("10") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var isOpen by remember { mutableStateOf(true) }
    var savedPhoto by remember { mutableStateOf<String?>(null) }
    var imageUri by remember { mutableStateOf<String?>(null) }
    var latitude by remember { mutableStateOf<Double?>(null) }
    var longitude by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(Unit) {
        runCatching {
            val id = SupabaseDataRepository.currentClinicId()
            val clinic = SupabaseDataRepository.clinic(id) ?: error("لم يتم العثور على العيادة.")
            savedPhoto = (clinic["image_path"] as? String)?.takeUnless { it.contains(':') }
            clinicId = id
            clinicName = clinic["name"]?.toString().orEmpty()
            doctorName = clinic["doctor_name"]?.toString().orEmpty()
            specialization = clinic["specialty"]?.toString().orEmpty()
            price = clinic["price"]?.toString().orEmpty()
            phone = clinic["phone"]?.toString().orEmpty()
            address = clinic["address"]?.toString().orEmpty()
            latitude = clinic["latitude"]?.toString()?.toDoubleOrNull()
            longitude = clinic["longitude"]?.toString()?.toDoubleOrNull()
            email = SupabaseRuntime.store.email().orEmpty()
            val settings = SupabaseDataRepository.clinicSettings(id)
            if (settings != null) {
                isOpen = settings["is_open"] as? Boolean ?: true
                duration = (settings["average_visit_minutes"] as? Number)?.toInt()?.toString() ?: "10"
                penalty = (settings["late_penalty_turns"] as? Number)?.toInt()?.toString() ?: "5"
            }
        }.onFailure { saveError = it.message ?: "تعذر تحميل إعدادات العيادة." }
        loaded = true
    }
    var showSpecialties by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    var clinicNameError by remember { mutableStateOf<String?>(null) }
    var doctorNameError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var priceError by remember { mutableStateOf<String?>(null) }
    var durationError by remember { mutableStateOf<String?>(null) }
    var addressError by remember { mutableStateOf<String?>(null) }

    val specialties = listOf("أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            imageUri = uri.toString()
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
        }
    }

    val clinicImage = com.example.myapplication.data.repository.rememberPhoto(imageUri ?: savedPhoto)

    Scaffold(
        containerColor = SettingsBackground,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, SettingsBorder)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Text("→", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF0F172A))
                    }
                    Text(
                        "إعدادات العيادة",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0F172A)
                    )
                }
            }
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, SettingsBorder)
            ) {
                Button(
                    onClick = {
                        if (!loaded || clinicId == null || saving) return@Button
                        clinicNameError = if (!InputValidation.isValidName(clinicName, 3, 120)) "اسم العيادة غير صحيح" else null
                        doctorNameError = if (!InputValidation.isValidName(doctorName, 3, 100)) "اسم الطبيب غير صحيح" else null
                        phoneError = if (!InputValidation.isValidEgyptianMobile(phone)) "أدخل رقم هاتف مصري صحيح" else null
                        val parsedPrice = price.trim().toDoubleOrNull()
                        priceError = if (!InputValidation.isValidPositiveAmount(price, 99_999_999.99)) "أدخل سعر كشف صحيح" else null
                        val turns = penalty.trim().toIntOrNull()
                        penaltyError = if (turns == null || turns < 0) "اكتب عددًا صحيحًا من صفر فأكثر" else null
                        val parsedDuration = duration.trim().toIntOrNull()
                        durationError = if (parsedDuration == null || parsedDuration !in 1..240) "مدة الكشف يجب أن تكون من 1 إلى 240 دقيقة" else null
                        addressError = if (address.trim().length !in 5..300) "أدخل عنواناً صحيحاً للعيادة" else null
                        val emailValid = InputValidation.isValidEmail(email) && email.trim() == SupabaseRuntime.store.email().orEmpty().trim()
                        val locationValid = (latitude == null && longitude == null) ||
                            (latitude != null && longitude != null && latitude!!.isFinite() && longitude!!.isFinite() &&
                                latitude!! in -90.0..90.0 && longitude!! in -180.0..180.0)

                        if (clinicNameError == null && doctorNameError == null &&
                            phoneError == null && priceError == null && durationError == null && penaltyError == null && addressError == null &&
                            specialization in specialties && emailValid && locationValid
                        ) {
                            saving = true
                            saveError = null
                            scope.launch {
                                try {
                                    val id = clinicId
                                        ?: throw IllegalStateException("تعذر تحديد العيادة الحالية. أعد فتح الشاشة.")
                                    if (email.trim() != SupabaseRuntime.store.email().orEmpty()) {
                                        throw IllegalStateException("تغيير البريد الإلكتروني يحتاج إلى تأكيد منفصل، ولم يتم حفظ التغيير.")
                                    }
                                    val upload = imageUri?.let { com.example.myapplication.data.repository.ProfilePhotos.upload(it, true) }
                                    val values = mapOf(
                                        "name" to clinicName.trim(),
                                        "doctor_name" to doctorName.trim(),
                                        "specialty" to specialization.trim(),
                                        "phone" to phone.trim(),
                                        "address" to address.trim(),
                                        "price" to parsedPrice,
                                        "latitude" to latitude,
                                        "longitude" to longitude
                                    )
                                    SupabaseDataRepository.update("clinics", mapOf("id" to "eq." + id),
                                        if (upload == null) values else values + ("image_path" to upload))
                                    if (upload != null) {
                                        val old = savedPhoto
                                        savedPhoto = upload
                                        imageUri = null
                                        com.example.myapplication.data.repository.ProfilePhotos.removeOld(old, true)
                                    }
                                    SupabaseDataRepository.updateProfile(
                                        SupabaseRuntime.store.userId() ?: error("سجّل الدخول مرة أخرى."),
                                        doctorName.trim(), phone.trim()
                                    )
                                    val settings = mapOf(
                                        "is_open" to isOpen,
                                        "late_penalty_turns" to turns,
                                        "average_visit_minutes" to parsedDuration
                                    )
                                    if (SupabaseDataRepository.clinicSettings(id) == null) {
                                        SupabaseDataRepository.insert("clinic_settings", settings + ("clinic_id" to id))
                                    } else {
                                        SupabaseDataRepository.updateClinicSettings(id, settings)
                                    }
                                    val message = "تم حفظ إعدادات العيادة بنجاح."
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                    onSaved()
                                } catch (error: Exception) {
                                    saveError = error.message ?: "تعذر حفظ الإعدادات."
                                } finally {
                                    saving = false
                                }
                            }
                        } else {
                            saveError = when {
                                specialization !in specialties -> "اختر التخصص الطبي من القائمة."
                                !emailValid -> "البريد الإلكتروني غير صحيح أو تغييره يحتاج تأكيداً منفصلاً."
                                !locationValid -> "إحداثيات الموقع غير صحيحة."
                                else -> "راجع الحقول المحددة بالأحمر ثم حاول مرة أخرى."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = loaded && clinicId != null && !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPrimary)
                ) {
                    Text(if (saving) "جارٍ الحفظ..." else "حفظ التعديلات", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, SettingsBorder)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("حالة العيادة", style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text(if (isOpen) "العيادة متاحة لاستقبال الحجوزات" else "العيادة مغلقة مؤقتاً",
                                style = MaterialTheme.typography.bodySmall, color = SettingsMuted)
                        }
                        Switch(checked = isOpen, onCheckedChange = { isOpen = it })
                    }
                    HorizontalDivider(color = SettingsBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (clinicImage != null) {
                            Image(
                                bitmap = clinicImage!!,
                                contentDescription = "صورة العيادة",
                                modifier = Modifier.size(width = 84.dp, height = 60.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Surface(
                                modifier = Modifier.size(width = 84.dp, height = 60.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFCCFBF1)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("✚", color = SettingsPrimary,
                                        style = MaterialTheme.typography.headlineMedium)
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("صورة العيادة أو الشعار", style = MaterialTheme.typography.labelLarge)
                            Text("اختر صورة من جهازك", style = MaterialTheme.typography.bodySmall,
                                color = SettingsMuted)
                        }
                        TextButton(onClick = { imagePicker.launch("image/*") }) {
                            Text(if (imageUri == null && savedPhoto == null) "رفع صورة" else "تغيير الصورة",
                                color = SettingsPrimary)
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, SettingsBorder)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsField("اسم العيادة", clinicName, { clinicName = it }, clinicNameError)
                    SettingsField("اسم الطبيب", doctorName, { doctorName = it }, doctorNameError)

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("التخصص", style = MaterialTheme.typography.labelMedium, color = Color(0xFF0F172A))
                        Box {
                            OutlinedButton(
                                onClick = { showSpecialties = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, SettingsBorder)
                            ) {
                                Text(specialization.ifBlank { "اختر التخصص" },
                                    modifier = Modifier.weight(1f), color = Color(0xFF0F172A))
                                Text("⌄", color = SettingsMuted)
                            }
                            DropdownMenu(expanded = showSpecialties, onDismissRequest = { showSpecialties = false }) {
                                specialties.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item) },
                                        onClick = { specialization = item; showSpecialties = false }
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            SettingsField(
                                "سعر الكشف (ج.م)", price, { price = it }, priceError,
                                keyboardType = KeyboardType.Number
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            SettingsField(
                                "مدة الكشف (دقيقة)", duration, { duration = it }, durationError,
                                keyboardType = KeyboardType.Number
                            )
                        }
                    }
                    SettingsField("عدد أدوار التأخير", penalty, { penalty = it }, penaltyError,
                        keyboardType = KeyboardType.Number)
                    Text("الافتراضي ٥ أدوار. الصفر يجعل المتأخر التالي بعد الكشف الجاري. التعديل يسري على الوصول الجديد فقط.",
                        style = MaterialTheme.typography.bodySmall)
                    SettingsField("رقم الهاتف", phone, { phone = it }, phoneError,
                        keyboardType = KeyboardType.Phone)
                    SettingsField("البريد الإلكتروني", email, { email = it },
                        keyboardType = KeyboardType.Email)
                    SettingsField("عنوان العيادة", address, { address = it }, addressError)
                    OutlinedButton(
                        onClick = { showMapPicker = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SettingsBorder)
                    ) {
                        Text("📍  تعديل موقع العيادة على الخريطة", color = SettingsPrimary)
                    }
                    if (latitude != null && longitude != null) {
                        Text(
                            "الموقع: %.5f, %.5f".format(java.util.Locale.US, latitude, longitude),
                            style = MaterialTheme.typography.bodySmall, color = SettingsMuted
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (showMapPicker) {
        ClinicMapPickerDialog(
            initialLatitude = latitude,
            initialLongitude = longitude,
            onDismiss = { showMapPicker = false },
            onLocationSelected = { lat, lng, selectedAddress ->
                latitude = lat
                longitude = lng
                if (selectedAddress.isNotBlank()) address = selectedAddress
                showMapPicker = false
            }
        )
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    minLines: Int = 1
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color(0xFF0F172A))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = minLines == 1,
            minLines = minLines,
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SettingsPrimary,
                focusedLabelColor = SettingsPrimary
            )
        )
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
