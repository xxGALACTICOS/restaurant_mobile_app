package com.example.myapplication.presentation.screens.auth

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.myapplication.data.repository.ClinicMockAccount
import com.example.myapplication.data.repository.ClinicMockRepository
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.screens.auth.LoginActivity
import com.example.myapplication.presentation.viewmodels.ClinicRegistrationViewModel
import com.example.myapplication.ui.theme.*

class ClinicRegistrationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicRegistrationScreen(
                    onBack = { finish() },
                    onValid = {
                        startActivity(Intent(this, LoginActivity::class.java))
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
fun ClinicRegistrationScreen(
    onBack: () -> Unit,
    onValid: () -> Unit,
    vm: ClinicRegistrationViewModel = viewModel()
) {
    var expanded by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val specialties = listOf("أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        vm.imageUri = uri?.toString() ?: vm.imageUri
    }

    val selectedImage by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = vm.imageUri
    ) {
        value = vm.imageUri?.let { imageUri ->
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(Uri.parse(imageUri))?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            AppTopBar("تسجيل حساب عيادة", onBack = onBack)
            Text(
                "عيادة بحد أقصى طبيب واحد لكل حساب",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AppCard(Modifier.fillMaxWidth()) {
                AppTextField(
                    value = vm.clinicName,
                    onValueChange = { vm.clinicName = it },
                    label = "اسم العيادة",
                    placeholder = "مثال: عيادة النور التخصصية",
                    error = vm.errors["clinicName"]
                )
                AppTextField(
                    value = vm.doctorName,
                    onValueChange = { vm.doctorName = it },
                    label = "اسم الطبيب",
                    placeholder = "مثال: د. أحمد محمد",
                    error = vm.errors["doctorName"]
                )

                Text("التخصص الطبي", style = MaterialTheme.typography.labelLarge)
                Box {
                    AppButton(
                        text = vm.specialization.ifEmpty { "اختر التخصص" },
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        outlined = true
                    )
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        specialties.forEach { specialty ->
                            DropdownMenuItem(
                                text = { Text(specialty) },
                                onClick = {
                                    vm.specialization = specialty
                                    expanded = false
                                }
                            )
                        }
                    }
                }
                vm.errors["specialization"]?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Small)
                ) {
                    AppTextField(
                        value = vm.phone,
                        onValueChange = { vm.phone = it },
                        label = "رقم الهاتف",
                        modifier = Modifier.weight(1f),
                        placeholder = "01012345678",
                        keyboardType = KeyboardType.Phone,
                        error = vm.errors["phone"]
                    )
                    AppTextField(
                        value = vm.price,
                        onValueChange = { vm.price = it },
                        label = "سعر الكشف (ج.م)",
                        modifier = Modifier.weight(1f),
                        placeholder = "300",
                        keyboardType = KeyboardType.Number,
                        error = vm.errors["price"]
                    )
                }

                AppTextField(
                    value = vm.email,
                    onValueChange = { vm.email = it },
                    label = "البريد الإلكتروني",
                    placeholder = "clinic@example.com",
                    keyboardType = KeyboardType.Email,
                    error = vm.errors["email"]
                )
                AppTextField(
                    value = vm.address,
                    onValueChange = { vm.address = it },
                    label = "عنوان العيادة",
                    placeholder = "45 شارع 9، المعادي، القاهرة",
                    error = vm.errors["address"]
                )

                Text("موقع العيادة على خرائط جوجل", style = MaterialTheme.typography.labelLarge)
                ClinicMapPreview()
                if (vm.selectedLatitude != null && vm.selectedLongitude != null) {
                    Text(
                        "تم تحديد الموقع: %.6f, %.6f".format(
                            java.util.Locale.US,
                            vm.selectedLatitude,
                            vm.selectedLongitude
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                AppButton(
                    text = if (vm.selectedLatitude == null) "تحديد الموقع على الخريطة" else "تغيير الموقع على الخريطة",
                    onClick = { showMapPicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    outlined = true
                )

                Text("صورة العيادة أو الشعار", style = MaterialTheme.typography.labelLarge)
                if (selectedImage != null) {
                    Image(
                        bitmap = selectedImage!!,
                        contentDescription = "صورة العيادة المختارة",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
                AppButton(
                    text = if (vm.imageUri == null) "رفع صورة العيادة (JPG أو PNG)" else "تغيير صورة العيادة",
                    onClick = { imagePicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    outlined = true
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Small)
                ) {
                    AppTextField(
                        value = vm.password,
                        onValueChange = { vm.password = it },
                        label = "كلمة المرور",
                        modifier = Modifier.weight(1f),
                        placeholder = "••••••••",
                        isPassword = true,
                        error = vm.errors["password"]
                    )
                    AppTextField(
                        value = vm.confirmPassword,
                        onValueChange = { vm.confirmPassword = it },
                        label = "تأكيد الكلمة",
                        modifier = Modifier.weight(1f),
                        placeholder = "••••••••",
                        isPassword = true,
                        error = vm.errors["confirmPassword"]
                    )
                }

                AppButton(
                    text = "إنشاء حساب العيادة",
                    onClick = {
                        if (vm.validate()) {
                            ClinicMockRepository.save(
                                context,
                                ClinicMockAccount(
                                    clinicName = vm.clinicName.trim(),
                                    doctorName = vm.doctorName.trim(),
                                    specialization = vm.specialization,
                                    phone = vm.phone.trim(),
                                    price = vm.price.trim(),
                                    email = vm.email.trim(),
                                    address = vm.address.trim(),
                                    password = vm.password,
                                    latitude = vm.selectedLatitude,
                                    longitude = vm.selectedLongitude,
                                    imageUri = vm.imageUri
                                )
                            )
                            Toast.makeText(context, "Clinic account created", Toast.LENGTH_SHORT).show()
                            onValid()

                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (showMapPicker) {
            ClinicMapPickerDialog(
                initialLatitude = vm.selectedLatitude,
                initialLongitude = vm.selectedLongitude,
                onDismiss = { showMapPicker = false },
                onLocationSelected = { latitude, longitude, selectedAddress ->
                    vm.selectedLatitude = latitude
                    vm.selectedLongitude = longitude
                    vm.selectedAddress = selectedAddress
                    if (selectedAddress.isNotBlank()) {
                        vm.address = selectedAddress
                    }
                    showMapPicker = false
                }
            )
        }
    }
}

@Composable
private fun ClinicMapPreview() {
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val mapBackground = MaterialTheme.colorScheme.surfaceContainerLow
    val roadColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(mapBackground),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = mapBackground)
            drawLine(roadColor, Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.65f), 12.dp.toPx())
            drawLine(roadColor, Offset(size.width * 0.2f, 0f), Offset(size.width * 0.65f, size.height), 9.dp.toPx())
            drawLine(roadColor, Offset(size.width * 0.8f, 0f), Offset(size.width * 0.45f, size.height), 7.dp.toPx())
            drawRect(color = outlineColor, style = Stroke(width = 1.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📍", style = MaterialTheme.typography.headlineMedium)
            Text(
                "معاينة موقع العيادة",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
