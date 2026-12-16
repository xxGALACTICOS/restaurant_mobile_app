package com.example.myapplication.presentation.screens.auth

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.presentation.components.*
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
                    onMap = { Toast.makeText(this, "سيتم ربط الخرائط في مرحلة Google Maps", Toast.LENGTH_SHORT).show() },
                    onValid = { Toast.makeText(this, "البيانات صحيحة مبدئياً - لم يتم الربط بالخادم بعد", Toast.LENGTH_LONG).show() }
                )
            }
        }
    }
}

@Composable
fun ClinicRegistrationScreen(
    onBack: () -> Unit,
    onMap: () -> Unit,
    onValid: () -> Unit,
    vm: ClinicRegistrationViewModel = viewModel()
) {
    var expanded by remember { mutableStateOf(false) }
    val specialties = listOf("أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        vm.imageUri = it?.toString() ?: vm.imageUri
    }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            AppTopBar("تسجيل حساب عيادة", onBack = onBack)
            Text("عيادة بحد أقصى طبيب واحد لكل حساب", style = MaterialTheme.typography.bodyMedium)
            AppCard(Modifier.fillMaxWidth()) {
                AppTextField(vm.clinicName, { vm.clinicName = it }, "اسم العيادة", placeholder = "مثال: عيادة النور التخصصية", error = vm.errors["clinicName"])
                AppTextField(vm.doctorName, { vm.doctorName = it }, "اسم الطبيب", placeholder = "مثال: د. أحمد محمد", error = vm.errors["doctorName"])
                Text("التخصص الطبي", style = MaterialTheme.typography.labelLarge)
                Box {
                    AppButton(vm.specialization.ifEmpty { "اختر التخصص" }, { expanded = true }, Modifier.fillMaxWidth(), outlined = true)
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        specialties.forEach { specialty ->
                            DropdownMenuItem(text = { Text(specialty) }, onClick = {
                                vm.specialization = specialty
                                expanded = false
                            })
                        }
                    }
                }
                vm.errors["specialization"]?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                AppTextField(vm.phone, { vm.phone = it }, "رقم الهاتف", placeholder = "01012345678", keyboardType = KeyboardType.Phone, error = vm.errors["phone"])
                AppTextField(vm.price, { vm.price = it }, "سعر الكشف (ج.م)", placeholder = "300", keyboardType = KeyboardType.Number, error = vm.errors["price"])
                AppTextField(vm.email, { vm.email = it }, "البريد الإلكتروني", placeholder = "clinic@example.com", keyboardType = KeyboardType.Email, error = vm.errors["email"])
                AppTextField(vm.address, { vm.address = it }, "عنوان العيادة", placeholder = "45 شارع 9، المعادي، القاهرة", error = vm.errors["address"])
                Text("موقع العيادة على خرائط جوجل", style = MaterialTheme.typography.labelLarge)
                AppButton("تحديد الموقع على الخريطة", onMap, Modifier.fillMaxWidth(), outlined = true)
                Text("صورة العيادة أو الشعار", style = MaterialTheme.typography.labelLarge)
                AppButton(if (vm.imageUri == null) "اختيار صورة العيادة" else "تم اختيار صورة - تغيير", { imagePicker.launch("image/*") }, Modifier.fillMaxWidth(), outlined = true)
                AppTextField(vm.password, { vm.password = it }, "كلمة المرور", placeholder = "8 أحرف على الأقل", isPassword = true, error = vm.errors["password"])
                AppTextField(vm.confirmPassword, { vm.confirmPassword = it }, "تأكيد الكلمة", placeholder = "أعد كتابة كلمة المرور", isPassword = true, error = vm.errors["confirmPassword"])
                AppButton("إنشاء حساب العيادة", { if (vm.validate()) onValid() }, Modifier.fillMaxWidth())
            }
        }
    }
}
