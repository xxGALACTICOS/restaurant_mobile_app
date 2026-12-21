package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import com.example.myapplication.data.repository.SupabaseDataRepository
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
                var clinicPhone by remember { mutableStateOf("") }
                var workingHours by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
                LaunchedEffect(clinic.id) {
                    runCatching {
                        val row = SupabaseDataRepository.clinic(clinic.id.toLong())
                        clinicPhone = row?.get("phone")?.toString().orEmpty()
                        workingHours = SupabaseDataRepository.workingHours(clinic.id.toLong())
                    }
                }
                ClinicDetailsScreen(
                    clinic = clinic,
                    clinicPhone = clinicPhone,
                    workingHours = workingHours,
                    onBack = { finish() },
                    onDirections = {
                        val lat = clinic.latitude
                        val lng = clinic.longitude
                        val query = if (lat != null && lng != null) {
                            "geo:" + lat + "," + lng + "?q=" + lat + "," + lng + "(" + Uri.encode(clinic.name) + ")"
                        } else {
                            "geo:0,0?q=" + Uri.encode(clinic.area + "، مصر")
                        }
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(query)))
                        } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(this, "لا يوجد تطبيق خرائط", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onCall = {
                        if (clinicPhone.matches(Regex("01[0125][0-9]{8}"))) {
                            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + clinicPhone)))
                        } else {
                            Toast.makeText(this, "رقم هاتف العيادة غير مسجل.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onBook = {
                        startActivity(Intent(this, BookAppointmentActivity::class.java).putExtra("clinic_id", clinic.id))
                    }
                )
            }
        }
    }
}

@Composable
fun ClinicDetailsScreen(clinic: ClinicSummary, clinicPhone: String, workingHours: List<Map<String, Any?>>, onBack: () -> Unit, onDirections: () -> Unit, onCall: () -> Unit, onBook: () -> Unit, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val favorite = dataVm.isFavorite(clinic.id)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                AppTopBar("تفاصيل العيادة", onBack = onBack, actions = {
                    IconButton(onClick = { dataVm.toggleFavorite(clinic.id) }, enabled = !dataVm.loading) {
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
            dataVm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Surface(Modifier.fillMaxWidth().height(160.dp), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
                Box(contentAlignment = Alignment.Center) {
                    Text(clinic.name, style = MaterialTheme.typography.headlineMedium)
                }
            }
            
            AppCard(Modifier.fillMaxWidth()) {
                Text(clinic.doctor, style = MaterialTheme.typography.headlineMedium)
                Text(clinic.specialty)
                Text("★ ${clinic.rating}     ${clinic.price} ج.م")
            }
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                AppBadge(if (clinic.openNow) "الدور متاح الآن" else "العيادة مغلقة", tone = if (clinic.openNow) BadgeTone.Success else BadgeTone.Neutral)
                Text("حالة الدور")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QueueValue("الدور الحالي", "—")
                    QueueValue("المنتظرون", if (clinic.waitingPatients >= 0) clinic.waitingPatients.toString() else "غير متاح")
                    QueueValue("الانتظار", if (clinic.waitingMinutes >= 0) clinic.waitingMinutes.toString() + " د" else "غير متاح")
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("عنوان العيادة", style = MaterialTheme.typography.titleMedium)
                Text(clinic.area.ifBlank { "العنوان غير مسجل" })
                Text("ساعات العمل", style = MaterialTheme.typography.titleMedium)
                if (workingHours.isEmpty()) {
                    Text("ساعات العمل غير محددة")
                } else {
                    val weekdays = listOf("السبت", "الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")
                    workingHours.sortedBy { (it["weekday"] as? Number)?.toInt() ?: 7 }.forEach { row ->
                        val day = (row["weekday"] as? Number)?.toInt() ?: -1
                        val enabled = row["enabled"] as? Boolean ?: false
                        val start = row["start_time"]?.toString()?.take(5).orEmpty()
                        val end = row["end_time"]?.toString()?.take(5).orEmpty()
                        if (day in 0..6) Text(weekdays[day] + ": " + if (enabled) start + " – " + end else "مغلق")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    AppButton("اتصال بالعيادة", onCall, Modifier.weight(1f), outlined = true)
                    AppButton("الاتجاهات", onDirections, Modifier.weight(1f), outlined = true)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("عن العيادة والطبيب", style = MaterialTheme.typography.titleLarge)
                Text("التخصص: " + clinic.specialty)
                Text("لا توجد تفاصيل إضافية محفوظة للعيادة.")
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("آراء المرضى", style = MaterialTheme.typography.titleLarge)
                Text("متوسط تقييم المرضى: " + clinic.rating.toString())
                val reviews = dataVm.clinicReviews(clinic.id)
                if (reviews.isEmpty()) Text("لا توجد تقييمات مسجلة بعد")
                reviews.forEach { review ->
                    HorizontalDivider()
                    Text("تقييم: " + review.rating.toString() + "/5")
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
