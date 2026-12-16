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
import com.example.myapplication.data.repository.ClinicMockAccount
import com.example.myapplication.data.repository.ClinicMockRepository
import com.example.myapplication.presentation.screens.auth.ClinicMapPickerDialog
import com.example.myapplication.ui.theme.MyApplicationTheme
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
    val account = remember { ClinicMockRepository.getAccount(context) }
    val extraPrefs = remember {
        context.getSharedPreferences("clinic_settings_mock", android.content.Context.MODE_PRIVATE)
    }

    var clinicName by remember { mutableStateOf(account?.clinicName.orEmpty()) }
    var doctorName by remember { mutableStateOf(account?.doctorName.orEmpty()) }
    var specialization by remember { mutableStateOf(account?.specialization.orEmpty()) }
    var description by remember {
        mutableStateOf(extraPrefs.getString("description", "عيادة متخصصة في تقديم رعاية طبية متميزة للمرضى.").orEmpty())
    }
    var price by remember { mutableStateOf(account?.price.orEmpty()) }
    var duration by remember { mutableStateOf(extraPrefs.getString("duration", "15").orEmpty()) }
    var phone by remember { mutableStateOf(account?.phone.orEmpty()) }
    var email by remember { mutableStateOf(account?.email.orEmpty()) }
    var address by remember { mutableStateOf(account?.address.orEmpty()) }
    var isOpen by remember { mutableStateOf(extraPrefs.getBoolean("is_open", true)) }
    var imageUri by remember { mutableStateOf(account?.imageUri) }
    var latitude by remember { mutableStateOf(account?.latitude) }
    var longitude by remember { mutableStateOf(account?.longitude) }
    var showSpecialties by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    var clinicNameError by remember { mutableStateOf<String?>(null) }
    var doctorNameError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var priceError by remember { mutableStateOf<String?>(null) }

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

    val clinicImage by produceState<ImageBitmap?>(initialValue = null, key1 = imageUri) {
        value = imageUri?.let { value ->
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(Uri.parse(value))?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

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
                        clinicNameError = if (clinicName.isBlank()) "أدخل اسم العيادة" else null
                        doctorNameError = if (doctorName.isBlank()) "أدخل اسم الطبيب" else null
                        phoneError = if (phone.length < 10) "أدخل رقم هاتف صحيح" else null
                        priceError = if (price.toDoubleOrNull() == null || price.toDoubleOrNull()!! <= 0) "أدخل سعر كشف صحيح" else null

                        if (clinicNameError == null && doctorNameError == null &&
                            phoneError == null && priceError == null && specialization.isNotBlank()
                        ) {
                            ClinicMockRepository.save(
                                context,
                                ClinicMockAccount(
                                    clinicName = clinicName.trim(),
                                    doctorName = doctorName.trim(),
                                    specialization = specialization,
                                    phone = phone.trim(),
                                    price = price.trim(),
                                    email = email.trim(),
                                    address = address.trim(),
                                    password = account?.password.orEmpty(),
                                    latitude = latitude,
                                    longitude = longitude,
                                    imageUri = imageUri
                                )
                            )
                            extraPrefs.edit()
                                .putString("description", description.trim())
                                .putString("duration", duration.trim())
                                .putBoolean("is_open", isOpen)
                                .apply()
                            Toast.makeText(context, "تم حفظ إعدادات العيادة بنجاح", Toast.LENGTH_SHORT).show()
                            onSaved()
                        } else if (specialization.isBlank()) {
                            Toast.makeText(context, "اختر التخصص الطبي", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPrimary)
                ) {
                    Text("حفظ التعديلات", fontWeight = FontWeight.SemiBold)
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
                            Text(if (imageUri == null) "رفع صورة" else "تغيير الصورة",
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

                    SettingsField("وصف العيادة", description, { description = it }, minLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            SettingsField(
                                "سعر الكشف (ج.م)", price, { price = it }, priceError,
                                keyboardType = KeyboardType.Number
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            SettingsField(
                                "مدة الكشف (دقيقة)", duration, { duration = it },
                                keyboardType = KeyboardType.Number
                            )
                        }
                    }
                    SettingsField("رقم الهاتف", phone, { phone = it }, phoneError,
                        keyboardType = KeyboardType.Phone)
                    SettingsField("البريد الإلكتروني", email, { email = it },
                        keyboardType = KeyboardType.Email)
                    SettingsField("عنوان العيادة", address, { address = it })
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
