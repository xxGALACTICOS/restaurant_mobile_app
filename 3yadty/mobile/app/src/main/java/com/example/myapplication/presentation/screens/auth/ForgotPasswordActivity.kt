package com.example.myapplication.presentation.screens.auth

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
                        Toast.makeText(this, "إذا كان البريد مسجلاً، ستصلك رسالة استعادة كلمة المرور.", Toast.LENGTH_LONG).show()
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
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            AppTopBar("استعادة كلمة المرور", onBack = onBack)
            AppCard(Modifier.fillMaxWidth()) {
                if (vm.sent) {
                    Text("تم إرسال طلب الاستعادة", style = MaterialTheme.typography.headlineMedium)
                    Text("افتح بريدك الإلكتروني واتبع رابط إعادة تعيين كلمة المرور. إذا لم تجد الرسالة، راجع مجلد الرسائل غير المرغوب فيها.")
                    AppButton("العودة لتسجيل الدخول", onDone, Modifier.fillMaxWidth())
                } else {
                    Text("نسيت كلمة المرور؟", style = MaterialTheme.typography.headlineMedium)
                    Text("أدخل البريد الإلكتروني المرتبط بحسابك لإرسال رابط استعادة كلمة المرور.")
                    AppTextField(
                        vm.email, { vm.email = it },
                        "البريد الإلكتروني", placeholder = "ahmed@example.com",
                        keyboardType = KeyboardType.Email
                    )
                    vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    AppButton("إرسال رابط الاستعادة", { vm.send() }, Modifier.fillMaxWidth(), enabled = !vm.loading)
                }
            }
        }
    }
}
