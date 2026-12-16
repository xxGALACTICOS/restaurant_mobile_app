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
// Temporary destination until the authentication forms are implemented.
class AuthPendingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val destination = intent.getStringExtra("destination").orEmpty()
        val type = intent.getStringExtra("account_type")
        setContent {
            MyApplicationTheme {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(Dimens.Medium)) {
                    AppTopBar(destination, onBack = { finish() })
                    Text(if (type == "patient") "مريض" else if (type == "clinic") "عيادة" else "")
                    Text("سيتم تنفيذ هذه الشاشة في المرحلة القادمة")
                }
            }
        }
    }
}
