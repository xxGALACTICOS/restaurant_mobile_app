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
class WelcomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                WelcomeScreen(
                    onRegister = { startActivity(Intent(this, AccountTypeActivity::class.java)) },
                    onLogin = { startActivity(Intent(this, LoginActivity::class.java)) }
                )
            }
        }
    }
}

@Composable
fun WelcomeScreen(onRegister: () -> Unit, onLogin: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(Dimens.Medium), horizontalAlignment = Alignment.CenterHorizontally) {
            AppBadge("ClinicCare", tone = BadgeTone.Primary)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Image(painterResource(R.drawable.welcome_illustration), contentDescription = null, modifier = Modifier.fillMaxWidth().height(256.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop)
                Spacer(Modifier.height(Dimens.Large))
                Text("رعايتك الصحية تبدأ من هنا", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Dimens.Small))
                Text("اكتشف أقرب العيادات، قارن أسعار الكشف وأوقات الانتظار، احجز موعدك وتابع دورك لحظة بلحظة من مكانك.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppButton("إنشاء حساب", onRegister, Modifier.fillMaxWidth())
            Spacer(Modifier.height(Dimens.Small))
            AppButton("تسجيل الدخول", onLogin, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}
