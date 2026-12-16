package com.example.myapplication.presentation.screens.auth

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.ForgotPasswordViewModel
import com.example.myapplication.ui.theme.*

class ForgotPasswordActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ForgotPasswordScreen(
                    onBack = { finish() },
                    onDone = {
                        Toast.makeText(this, "انتهت التجربة المحلية - لم تتغير كلمة المرور فعلياً", Toast.LENGTH_LONG).show()
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    vm: ForgotPasswordViewModel = viewModel()
) {
    val goBack = { if (vm.step > 1) vm.back() else onBack() }
    BackHandler(enabled = vm.step > 1) { vm.back() }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            AppTopBar("استعادة كلمة المرور", onBack = goBack)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("إرسال الرمز", "رمز التحقق", "كلمة جديدة").forEachIndexed { index, label ->
                    AppBadge(label, tone = if (vm.step == index + 1) BadgeTone.Primary else BadgeTone.Neutral)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                when (vm.step) {
                    1 -> {
                        Text("نسيت كلمة المرور؟", style = MaterialTheme.typography.headlineMedium)
                        Text("أدخل بريدك الإلكتروني أو رقم هاتفك المسجل.")
                        AppTextField(vm.identifier, { vm.identifier = it }, "البريد الإلكتروني أو رقم الهاتف", placeholder = "ahmed@example.com أو 01012345678")
                    }
                    2 -> {
                        Text("أدخل رمز التحقق", style = MaterialTheme.typography.headlineMedium)
                        Text("وضع تجريبي: لم يتم إرسال رمز فعلي. أدخل 6 أرقام لتجربة الواجهة.")
                        AppTextField(vm.code, { vm.code = it.filter { c -> c in '0'..'9' }.take(6) }, "رمز التحقق", keyboardType = KeyboardType.Number)
                    }
                    3 -> {
                        Text("تعيين كلمة مرور جديدة", style = MaterialTheme.typography.headlineMedium)
                        Text("اختر كلمة مرور لا تقل عن 8 أحرف.")
                        AppTextField(vm.password, { vm.password = it }, "كلمة المرور الجديدة", isPassword = true)
                        AppTextField(vm.confirmPassword, { vm.confirmPassword = it }, "تأكيد كلمة المرور", isPassword = true)
                    }
                }
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                AppButton(
                    when (vm.step) { 1 -> "إرسال رمز التحقق"; 2 -> "تأكيد الرمز"; else -> "حفظ كلمة المرور" },
                    { if (vm.next()) onDone() },
                    Modifier.fillMaxWidth()
                )
            }
        }
    }
}
