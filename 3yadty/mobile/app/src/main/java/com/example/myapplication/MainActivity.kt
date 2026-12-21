package com.example.myapplication

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.myapplication.data.repository.SupabaseAuthRepository
import com.example.myapplication.domain.repository.AccountRole
import com.example.myapplication.presentation.screens.auth.SplashScreen
import com.example.myapplication.presentation.screens.auth.WelcomeActivity
import com.example.myapplication.presentation.screens.clinic.ClinicDashboardActivity
import com.example.myapplication.presentation.screens.patient.PatientHomeActivity
import com.example.myapplication.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                SplashScreen {
                    lifecycleScope.launch {
                        val session = SupabaseAuthRepository.restoreSession()
                        val destination = when (session?.role) {
                            AccountRole.Patient -> PatientHomeActivity::class.java
                            AccountRole.Clinic -> ClinicDashboardActivity::class.java
                            null -> WelcomeActivity::class.java
                        }
                        startActivity(Intent(this@MainActivity, destination))
                        finish()
                    }
                }
            }
        }
    }
}
