package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class ClinicDetailsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val clinic = PatientRepositories.clinics.items.find { it.id == intent.getIntExtra("clinic_id", -1) }
        if (clinic == null) {
            finish()
            return
        }
        setContent {
            MyApplicationTheme {
                ClinicDetailsScreen(clinic, onBack = { finish() }, onDirections = {
                    val uri = Uri.parse("geo:0,0?q=" + Uri.encode(clinic.area + "، القاهرة، مصر"))
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(this, "لا يوجد تطبيق خرائط", Toast.LENGTH_SHORT).show()
                    }
                }, onCall = {
                    Toast.makeText(this, "رقم العيادة غير متاح في البيانات التجريبية", Toast.LENGTH_SHORT).show()
                }, onBook = {
                    startActivity(Intent(this, BookAppointmentActivity::class.java).putExtra("clinic_id", clinic.id))
                })
            }
        }
    }
}

@Composable
fun ClinicDetailsScreen(clinic: ClinicSummary, onBack: () -> Unit, onDirections: () -> Unit, onCall: () -> Unit, onBook: () -> Unit, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val favorite = dataVm.isFavorite(clinic.id)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                AppTopBar("تفاصيل العيادة", onBack = onBack, actions = {
                    IconButton(onClick = { dataVm.toggleFavorite(clinic.id) }) {
                        Icon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (favorite) "إزالة من المفضلة" else "إضافة للمفضلة", tint = MaterialTheme.colorScheme.error)
                    }
                })
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(Dimens.Medium),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Medium), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("سعر الكشف")
                        Text("${clinic.price} ج.م", style = MaterialTheme.typography.titleLarge)
                    }
                    AppButton("احجز الآن", onBook, Modifier.weight(1f))
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            Surface(Modifier.fillMaxWidth().height(160.dp), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
                Box(contentAlignment = Alignment.Center) {
                    Text(clinic.name, style = MaterialTheme.typography.headlineMedium)
                }
            }
            AppBadge("بيانات تجريبية")
            AppCard(Modifier.fillMaxWidth()) {
                Text(clinic.doctor, style = MaterialTheme.typography.headlineMedium)
                Text(clinic.specialty)
                Text("★ ${clinic.rating}     ${clinic.price} ج.م")
            }
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                AppBadge(if (clinic.openNow) "الدور متاح الآن" else "العيادة مغلقة", tone = if (clinic.openNow) BadgeTone.Success else BadgeTone.Neutral)
                Text("حالة الدور التجريبية")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QueueValue("الدور الحالي", if (clinic.openNow) "8" else "—")
                    QueueValue("المنتظرون", clinic.waitingPatients.toString())
                    QueueValue("الانتظار", "${clinic.waitingMinutes} د")
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("عنوان العيادة", style = MaterialTheme.typography.titleMedium)
                Text("${clinic.area}، القاهرة")
                Text("ساعات العمل", style = MaterialTheme.typography.titleMedium)
                Text("السبت – الخميس: 01:00 م – 10:00 م (تجريبي)")
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    AppButton("اتصال بالعيادة", onCall, Modifier.weight(1f), outlined = true)
                    AppButton("الاتجاهات", onDirections, Modifier.weight(1f), outlined = true)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("عن العيادة والطبيب", style = MaterialTheme.typography.titleLarge)
                Text("عيادة متخصصة في ${clinic.specialty} مع نظام حجز إلكتروني.")
                Text("المؤهلات ستتوفر بعد الربط بالخادم.")
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("آراء المرضى", style = MaterialTheme.typography.titleLarge)
                Text("★ ${clinic.rating} — تقييم تجريبي")
                val reviews = dataVm.clinicReviews(clinic.id)
                if (reviews.isEmpty()) Text("لا توجد تقييمات محلية بعد")
                reviews.forEach { review ->
                    HorizontalDivider()
                    Text("تقييم محلي: ${review.rating}/5")
                    if (review.comment.isNotBlank()) Text(review.comment)
                }
            }
        }
    }
}

@Composable
private fun QueueValue(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.headlineMedium)
    }
}
