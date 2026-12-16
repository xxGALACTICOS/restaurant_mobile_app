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
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1500)
        onFinished()
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(Dimens.Large), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Image(painterResource(R.drawable.clinic_logo), contentDescription = "ClinicCare", modifier = Modifier.padding(16.dp).size(64.dp).clip(MaterialTheme.shapes.large))
            }
            Spacer(Modifier.height(Dimens.Medium))
            Text("ClinicCare", style = MaterialTheme.typography.displayMedium)
            Text("احجز دورك بسهولة", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 2.dp)
            Spacer(Modifier.height(Dimens.Small))
            Text("جاري تجهيز تجربتك الصحية...", style = MaterialTheme.typography.labelSmall)
        }
    }
}
