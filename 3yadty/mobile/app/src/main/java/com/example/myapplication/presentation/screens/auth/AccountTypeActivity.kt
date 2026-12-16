package com.example.myapplication.presentation.screens.auth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.R
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*
class AccountTypeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AccountTypeScreen(onBack = { finish() }, onContinue = { type ->
                    if (type == "patient") startActivity(Intent(this, PatientRegistrationActivity::class.java)) else startActivity(Intent(this, ClinicRegistrationActivity::class.java))
                })
            }
        }
    }
}

@Composable
fun AccountTypeScreen(onBack: () -> Unit, onContinue: (String) -> Unit) {
    var type by rememberSaveable { mutableStateOf("patient") }
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(Dimens.Medium)) {
            AppTopBar("اختيار نوع الحساب", onBack = onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                Text("كيف ستستخدم ClinicCare؟", style = MaterialTheme.typography.headlineLarge)
                Text("اختر نوع الحساب المناسب للبدء في استخدام التطبيق.")
                Spacer(Modifier.height(Dimens.Large))
                AccountOption("مريض", "ابحث عن العيادات واحجز وتابع دورك", type == "patient", { type = "patient" })
                Spacer(Modifier.height(Dimens.Medium))
                AccountOption("عيادة", "أدر الحجوزات والمرضى والإيرادات", type == "clinic", { type = "clinic" })
            }
            AppButton(if (type == "patient") "متابعة كمريض" else "متابعة كعيادة", { onContinue(type) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AccountOption(title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), selected = selected, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}
