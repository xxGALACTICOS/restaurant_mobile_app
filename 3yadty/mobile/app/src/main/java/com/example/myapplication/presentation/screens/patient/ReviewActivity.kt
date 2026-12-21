package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.PatientBooking
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class ReviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val booking = PatientRepositories.bookings.items.find { it.reference == intent.getStringExtra("reference") && it.status == "Completed" }
        if (booking == null) { finish(); return }
        setContent { MyApplicationTheme { ReviewScreen(booking, { finish() }) } }
    }
}

@Composable
fun ReviewScreen(booking: PatientBooking, onBack: () -> Unit, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var comment by rememberSaveable { mutableStateOf("") }

    val submitted = dataVm.hasReview(booking.reference)
    val clinic = dataVm.clinicItems.find { it.id == booking.clinicId }
    Scaffold(topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("كتابة تقييم", onBack = onBack) } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = if (submitted) Arrangement.Center else Arrangement.Top) {
            AppCard(Modifier.fillMaxWidth()) {
                if (submitted) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(64.dp), tint = Success)
                        Text("شكراً لتقييمك!", style = MaterialTheme.typography.headlineMedium)
                        Text("تم تحميل هذا التقييم من قاعدة بيانات العيادة.")
                        AppButton("العودة لحجوزاتي", onBack, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                        Icon(Icons.Outlined.LocalHospital, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(clinic?.doctor ?: "العيادة", style = MaterialTheme.typography.titleMedium)
                            Text("${clinic?.specialty.orEmpty()} • ${booking.date}")
                        }
                    }
                    HorizontalDivider()
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("كيف كانت تجربتك في العيادة؟")
                        Row {
                            (1..5).forEach { star ->
                                IconButton(onClick = { rating = star }) {
                                    Icon(if (star <= rating) Icons.Filled.Star else Icons.Outlined.StarBorder, "$star من 5", Modifier.size(32.dp),
                                        tint = if (star <= rating) Warning else MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                        Text(if (rating == 0) "اختر التقييم" else listOf("سيء", "مقبول", "جيد", "جيد جداً", "ممتاز")[rating-1] + " ($rating من 5)")
                    }
                    Text("رأيك في الطبيب والانتظار")
                    OutlinedTextField(comment, { if (it.length <= 500) comment = it }, Modifier.fillMaxWidth(), minLines = 4,
                        placeholder = { Text("شاركنا تجربتك لمساعدة المرضى الآخرين...") }, supportingText = { Text("${comment.length}/500") })
                    dataVm.reviewError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    AppButton("إرسال التقييم", { dataVm.submitReview(booking.reference, rating, comment) }, Modifier.fillMaxWidth(), enabled = rating > 0 && !dataVm.loading)
                }
            }
        }
    }
}
