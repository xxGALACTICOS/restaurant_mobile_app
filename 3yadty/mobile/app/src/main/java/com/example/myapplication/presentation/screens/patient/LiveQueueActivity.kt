package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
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
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.PatientBooking
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class LiveQueueActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val booking = MockBookings.items.find { it.reference == intent.getStringExtra("reference") && it.status == "Upcoming" }
        if (booking == null) { finish(); return }
        setContent { MyApplicationTheme { LiveQueueScreen(booking, onBack = { finish() }) } }
    }
}

@Composable
fun LiveQueueScreen(booking: PatientBooking, onBack: () -> Unit) {
    val clinic = MockClinics.items.find { it.id == booking.clinicId }
    val current = if (booking.queueNumber > 8) 8 else 0
    val ahead = (booking.queueNumber - current - 1).coerceAtLeast(0)
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("متابعة الدور", onBack = onBack) } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            AppBadge("محاكاة الدور — ليست بيانات مباشرة", tone = BadgeTone.Warning)
            AppCard(Modifier.fillMaxWidth()) {
                Text(clinic?.doctor ?: "العيادة", style = MaterialTheme.typography.titleLarge)
                Text("${booking.date} • ${booking.period}")
                Text("رقم الحجز: ${booking.reference}")
            }
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("رقم دورك")
                    Text(booking.queueNumber.toString(), style = MaterialTheme.typography.displayLarge)
                    AppBadge("حجز مؤكد", tone = BadgeTone.Success)
                }
                HorizontalDivider()
                Text("الدور الحالي: " + if (current == 0) "لم يبدأ" else current.toString())
                Text("أمامك: $ahead")
                Text("الانتظار المتوقع: ${booking.waitingMinutes} دقيقة")
                LinearProgressIndicator(progress = { current.toFloat() / booking.queueNumber.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("حالة الحجز", style = MaterialTheme.typography.titleLarge)
                Text("✓ تم تأكيد الحجز")
                Text("○ في انتظار تسجيل الوصول")
                Text("○ انتظار الكشف")
                Text("○ داخل غرفة الطبيب")
                Text("○ اكتمل الكشف")
            }
            Text("سيتم تحديث الدور الفعلي تلقائياً بعد ربط الخادم.")
            AppButton("رجوع", onBack, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}
