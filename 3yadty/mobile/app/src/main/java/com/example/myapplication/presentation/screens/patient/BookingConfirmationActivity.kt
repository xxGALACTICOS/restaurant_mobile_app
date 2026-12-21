package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import com.example.myapplication.data.repository.PatientRepositories
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.*
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class BookingConfirmationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val booking = PatientRepositories.bookings.items.find { it.reference == intent.getStringExtra("reference") }
        val clinic = PatientRepositories.clinics.items.find { it.id == booking?.clinicId }
        if (booking == null || clinic == null) { finish(); return }
        setContent {
            MyApplicationTheme {
                BookingConfirmationScreen(booking, clinic, onTrack = {
                    startActivity(Intent(this, LiveQueueActivity::class.java).putExtra("reference", booking.reference))
                }, onHome = {
                    startActivity(Intent(this, PatientHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    finish()
                })
            }
        }
    }
}

@Composable
fun BookingConfirmationScreen(booking: PatientBooking, clinic: ClinicSummary, onTrack: () -> Unit, onHome: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.CheckCircle, "تم الحجز", modifier = Modifier.size(56.dp), tint = Success)
                    Text("تم الحجز بنجاح", style = MaterialTheme.typography.headlineMedium)
                    Text("تم تسجيل الحجز لدى العيادة")
                }
                HorizontalDivider()
                BookingRow("العيادة", clinic.doctor)
                BookingRow("رقم المرجع", booking.reference)
                BookingRow("تاريخ الموعد", booking.date)
                BookingRow("الفترة", booking.period)
                HorizontalDivider()
                BookingRow("رقم دورك", booking.queueNumber.toString())
                BookingRow("الانتظار المتوقع", if (booking.waitingMinutes >= 0) booking.waitingMinutes.toString() + " دقيقة" else "غير متاح حالياً")
            }
            AppButton("تتبع دوري", onTrack, Modifier.fillMaxWidth())
            AppButton("العودة للرئيسية", onHome, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

@Composable
private fun BookingRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
        Text(label, Modifier.weight(1f))
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    }
}
