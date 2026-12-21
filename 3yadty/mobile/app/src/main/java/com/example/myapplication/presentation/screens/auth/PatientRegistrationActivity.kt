package com.example.myapplication.presentation.screens.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.example.myapplication.presentation.viewmodels.PatientRegistrationViewModel
import com.example.myapplication.ui.theme.*

class PatientRegistrationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                PatientRegistrationScreen(
                    onBack = { finish() },
                    onLogin = { startActivity(Intent(this, LoginActivity::class.java)); finish() },
                    onValid = { message ->
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        startActivity(Intent(this, LoginActivity::class.java))
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
fun PatientRegistrationScreen(
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onValid: (String) -> Unit,
    vm: PatientRegistrationViewModel = viewModel()
) {
    LaunchedEffect(vm.successMessage) { vm.successMessage?.let(onValid) }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            AppTopBar("إنشاء حساب مريض", onBack = onBack)
            Text("سجل بياناتك للبدء في حجز العيادات", style = MaterialTheme.typography.bodyMedium)
            AppCard(Modifier.fillMaxWidth()) {
                AppTextField(vm.name, { vm.name = it }, "الاسم بالكامل", placeholder = "مثال: أحمد محمود علي", error = vm.errors["name"])
                AppTextField(vm.phone, { vm.phone = it }, "رقم الهاتف", placeholder = "01012345678", keyboardType = KeyboardType.Phone, error = vm.errors["phone"])
                AppTextField(vm.email, { vm.email = it }, "البريد الإلكتروني", placeholder = "ahmed@example.com", keyboardType = KeyboardType.Email, error = vm.errors["email"])
                AppTextField(vm.password, { vm.password = it }, "كلمة المرور", placeholder = "8 أحرف على الأقل", isPassword = true, error = vm.errors["password"])
                AppTextField(vm.confirmPassword, { vm.confirmPassword = it }, "تأكيد كلمة المرور", placeholder = "أعد كتابة كلمة المرور", isPassword = true, error = vm.errors["confirm"])
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(vm.acceptedTerms, { vm.acceptedTerms = it })
                    Text("أوافق على الشروط والأحكام وسياسة الخصوصية", style = MaterialTheme.typography.bodySmall)
                }
                vm.errors["terms"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                vm.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                AppButton("إنشاء حساب", { vm.register() }, Modifier.fillMaxWidth(), enabled = !vm.loading)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("لديك حساب بالفعل?")
                TextButton(onClick = onLogin) { Text("تسجيل الدخول") }
            }
        }
    }
}
