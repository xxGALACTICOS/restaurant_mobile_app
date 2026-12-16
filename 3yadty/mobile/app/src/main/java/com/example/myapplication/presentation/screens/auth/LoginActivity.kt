package com.example.myapplication.presentation.screens.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.myapplication.domain.repository.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.R
import com.example.myapplication.data.repository.ClinicMockRepository
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.screens.clinic.ClinicDashboardActivity
import com.example.myapplication.presentation.screens.patient.PatientHomeActivity
import com.example.myapplication.presentation.viewmodels.LoginViewModel
import com.example.myapplication.ui.theme.*

class LoginActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                LoginScreen(
                    onBack = { finish() },
                    onRegister = { startActivity(Intent(this, AccountTypeActivity::class.java)) },
                    onForgotPassword = {
                        startActivity(Intent(this, ForgotPasswordActivity::class.java))
                    },
                    onClinicLogin = { identifier, password ->
                        val clinic = ClinicMockRepository.findByIdentifier(this, identifier)
                        if (clinic == null) {
                            false
                        } else {
                            if (clinic.password == password) {
                                startActivity(Intent(this, ClinicDashboardActivity::class.java))
                                finish()
                            } else {
                                Toast.makeText(this, "Incorrect password", Toast.LENGTH_SHORT).show()
                            }
                            true
                        }
                    },
                    onValid = { session ->
                        when (session.role) {
                            AccountRole.Patient -> startActivity(Intent(this, PatientHomeActivity::class.java))
                            AccountRole.Clinic -> startActivity(Intent(this, ClinicDashboardActivity::class.java))
                        }
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
fun LoginScreen(
    onBack: () -> Unit,
    onRegister: () -> Unit,
    onForgotPassword: () -> Unit,
    onClinicLogin: (String, String) -> Boolean,
    onValid: (AuthSession) -> Unit,
    vm: LoginViewModel = viewModel()
) {
    LaunchedEffect(vm.session) { vm.session?.let(onValid) }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(Dimens.Medium)) {
            AppTopBar("", onBack = onBack, actions = {
                Image(painterResource(R.drawable.clinic_logo), "ClinicCare", Modifier.size(40.dp).clip(MaterialTheme.shapes.medium))
            })
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center
            ) {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
                        Text("مرحباً بعودتك", style = MaterialTheme.typography.headlineLarge)
                        Text("سجل دخولك لمتابعة مواعيدك ودورك المباشر.")
                        AppTextField(
                            value = vm.identifier,
                            onValueChange = { vm.identifier = it },
                            label = "البريد الإلكتروني أو رقم الهاتف",
                            placeholder = "example@mail.com أو 010...",
                            error = vm.identifierError
                        )
                        AppTextField(
                            value = vm.password,
                            onValueChange = { vm.password = it },
                            label = "كلمة المرور",
                            isPassword = true,
                            error = vm.passwordError
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(vm.rememberMe, { vm.rememberMe = it })
                                Text("تذكرني", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = onForgotPassword) { Text("نسيت كلمة المرور؟") }
                        }
                        if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        AppButton(
                            "تسجيل الدخول",
                            {
                                if (vm.validate() && !onClinicLogin(vm.identifier, vm.password)) {
                                    vm.login()
                                }
                            },
                            Modifier.fillMaxWidth(),
                            enabled = !vm.loading
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("ليس لديك حساب؟")
                TextButton(onClick = onRegister) { Text("إنشاء حساب جديد") }
            }
        }
    }
}
