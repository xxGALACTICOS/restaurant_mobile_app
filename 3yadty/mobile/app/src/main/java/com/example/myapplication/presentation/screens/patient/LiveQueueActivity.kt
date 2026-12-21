package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.PatientBooking
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class LiveQueueActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val booking = PatientRepositories.bookings.items.find { it.reference == intent.getStringExtra("reference") && it.status == "Upcoming" }
        if (booking == null) { finish(); return }
        setContent {
            MyApplicationTheme {
                LiveQueueScreen(booking, onBack = { finish() }, onOpen = { index ->
                    val target = when(index) {
                        0 -> PatientHomeActivity::class.java
                        1 -> ClinicSearchActivity::class.java
                        2 -> MyAppointmentsActivity::class.java
                        4 -> PatientProfileActivity::class.java
                        else -> null
                    }
                    if (index == 3) {
                        startActivity(io.flutter.embedding.android.FlutterActivity.withNewEngine()
                            .initialRoute("/patient-ai-assistant").build(this))
                    } else if (target != null) {
                        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        finish()
                    }
                })
            }
        }
    }
}

@Composable
fun LiveQueueScreen(booking: PatientBooking, onBack: () -> Unit, onOpen: (Int) -> Unit = {}, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val clinic = dataVm.clinicItems.find { it.id == booking.clinicId }
    var liveBooking by remember { mutableStateOf(booking) }
    var queueInfo by remember { mutableStateOf<Map<String, Any?>?>(null) }
    LaunchedEffect(booking.reference) {
        while (true) {
            runCatching { SupabasePatientStore.refreshBookings() }
            liveBooking = PatientRepositories.bookings.items.firstOrNull { it.reference == booking.reference } ?: booking
            queueInfo = runCatching { SupabaseDataRepository.bookingQueueInfo(booking.reference) }.getOrNull()
            delay(30_000)
        }
    }
    val currentBooking = liveBooking
    val current = (queueInfo?.get("current") as? Number)?.toInt() ?: 0
    val ahead = (queueInfo?.get("ahead") as? Number)?.toInt() ?: 0
    val waitingMinutes = (queueInfo?.get("waiting_minutes") as? Number)?.toInt() ?: currentBooking.waitingMinutes
    val waitingText = if (waitingMinutes >= 0) waitingMinutes.toString() + " د" else "غير متاح"
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface {
                Column(Modifier.statusBarsPadding()) {
                    AppTopBar("تتبع الدور المباشر", onBack = onBack)
                    Text("يتم تحديث حالة الدور تلقائياً كل 30 ثانية", Modifier.padding(horizontal = Dimens.Medium, vertical = Dimens.Small), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        bottomBar = {
            NavigationBar {
                listOf("الرئيسية", "العيادات", "حجوزاتي", "المساعد", "حسابي").forEachIndexed { index, label ->
                    NavigationBarItem(index == 2, { onOpen(index) }, icon = { Icon(patientNavIcons[index], null) }, label = { Text(label) })
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            AppCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.LocalHospital, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(clinic?.doctor ?: "العيادة", style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(clinic?.specialty, clinic?.area).joinToString(" • "), style = MaterialTheme.typography.bodySmall)
                    }
                    AppBadge(currentBooking.reference)
                }
                Text("${currentBooking.date} • ${currentBooking.period}", style = MaterialTheme.typography.bodySmall)
            }
            if (current > 0 && waitingMinutes in 0..25) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.padding(Dimens.Medium), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                        Icon(Icons.Outlined.NotificationsActive, null)
                        Text("تنبيه: دورك يقترب. يرجى التواجد قبل دورك بـ 15 دقيقة.")
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("رقم دورك")
                    Text(currentBooking.queueNumber.toString(), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                }
                Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().padding(Dimens.Small), horizontalArrangement = Arrangement.SpaceEvenly) {
                        QueueMetric("الدور الحالي", if (current == 0) "—" else current.toString(), Modifier.weight(1f))
                        QueueMetric("مرضى قبلك", ahead.toString(), Modifier.weight(1f))
                        QueueMetric("وقت الانتظار", waitingText, Modifier.weight(1f))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("تقدم الطابور")
                    Text("$current من ${currentBooking.queueNumber}")
                }
                LinearProgressIndicator(progress = { (current.toFloat() / currentBooking.queueNumber.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary)
                    Text("تُعرض أرقام الدور فقط دون أسماء حفاظاً على خصوصية المرضى.", style = MaterialTheme.typography.bodySmall)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("مراحل الموعد", style = MaterialTheme.typography.titleLarge)
                val status = currentBooking.databaseStatus.lowercase()
                val completedStages = listOf(
                    status in listOf("pending", "confirmed", "checked_in", "in_progress", "completed"),
                    status in listOf("checked_in", "in_progress", "completed"),
                    status == "checked_in",
                    status in listOf("in_progress", "completed"),
                    status == "completed"
                )
                if (status == "cancelled" || status == "skipped") {
                    Text(if (status == "cancelled") "تم إلغاء الحجز" else "تم تخطي الدور")
                } else {
                    listOf("تم استلام الحجز", "تم تسجيل الوصول", "في انتظار الكشف", "داخل غرفة الطبيب", "اكتمل الكشف").forEachIndexed { index, label ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                            Icon(if (completedStages[index]) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null,
                                tint = if (completedStages[index]) Success else MaterialTheme.colorScheme.outline)
                            Text(label)
                        }
                    }
                }
                }
            AppCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text("تعليمات الوصول للعيادة", style = MaterialTheme.typography.titleMedium)
                        Text("عند وصولك إلى العيادة، أبلغ الاستقبال برقم المرجع ${currentBooking.reference} لتأكيد حضورك.")
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}
