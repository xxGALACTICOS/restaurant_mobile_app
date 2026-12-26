package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import android.widget.Toast
import com.example.myapplication.data.repository.PatientRepositories
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.patient.EditProfileViewModel
import com.example.myapplication.ui.theme.*

class EditPatientProfileActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MyApplicationTheme { EditPatientProfileScreen(onBack = { finish() }, onSaved = { message ->
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            finish()
        }) } }
    }
}

@Composable
fun EditPatientProfileScreen(onBack: () -> Unit, onSaved: (String) -> Unit, vm: EditProfileViewModel = viewModel()) {
    LaunchedEffect(vm.saved) { if (vm.saved) onSaved(vm.successMessage ?: "تم حفظ البيانات.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.imageUri = uri.toString()
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("تعديل الملف الشخصي", onBack = onBack) } },
        bottomBar = { Surface { AppButton("حفظ التغييرات", { vm.save() },
            Modifier.fillMaxWidth().navigationBarsPadding().padding(Dimens.Medium), enabled = !vm.loading) } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.requestError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PatientAvatar(vm.name, path = vm.imageUri)
                    TextButton(onClick = { picker.launch("image/*") }) {
                        Text(if (vm.imageUri == null) "تغيير الصورة الشخصية" else "تم اختيار صورة - تغيير")
                    }
                }
                AppTextField(vm.name, { vm.name = it }, "الاسم بالكامل", error = vm.errors["name"])
                AppTextField(vm.phone, { vm.phone = it }, "رقم الهاتف", keyboardType = KeyboardType.Phone, error = vm.errors["phone"])
                AppTextField(vm.email, { vm.email = it }, "البريد الإلكتروني", keyboardType = KeyboardType.Email, error = vm.errors["email"])
            }
        }
    }
}
