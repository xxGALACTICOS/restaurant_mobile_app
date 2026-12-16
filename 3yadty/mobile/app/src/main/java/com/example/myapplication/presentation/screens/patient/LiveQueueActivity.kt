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
                    if (target != null) {
                        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        finish()
                    } else Toast.makeText(this, "المساعد الذكي قريباً", Toast.LENGTH_SHORT).show()
                })
            }
        }
    }
}

@Composable
fun LiveQueueScreen(booking: PatientBooking, onBack: () -> Unit, onOpen: (Int) -> Unit = {}, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val clinic = dataVm.clinicItems.find { it.id == booking.clinicId }
    val current = if (booking.queueNumber > 8) 8 else 0
    val ahead = (booking.queueNumber - current - 1).coerceAtLeast(0)
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface {
                Column(Modifier.statusBarsPadding()) {
                    AppTopBar("تتبع الدور المباشر", onBack = onBack)
                    Text("بيانات تجريبية — لا يوجد تحديث مباشر", Modifier.padding(horizontal = Dimens.Medium, vertical = Dimens.Small), style = MaterialTheme.typography.bodySmall)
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
                    AppBadge(booking.reference)
                }
                Text("${booking.date} • ${booking.period}", style = MaterialTheme.typography.bodySmall)
            }
            if (current > 0 && booking.waitingMinutes <= 25) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.large) {
                    Row(Modifier.padding(Dimens.Medium), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                        Icon(Icons.Outlined.NotificationsActive, null)
                        Text("تنبيه تجريبي: دورك يقترب. يرجى التواجد قبل دورك بـ 15 دقيقة.")
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("رقم دورك")
                    Text(booking.queueNumber.toString(), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                }
                Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().padding(Dimens.Small), horizontalArrangement = Arrangement.SpaceEvenly) {
                        QueueMetric("الدور الحالي", if (current == 0) "—" else current.toString(), Modifier.weight(1f))
                        QueueMetric("مرضى قبلك", ahead.toString(), Modifier.weight(1f))
                        QueueMetric("المتبقي", "${booking.waitingMinutes} د", Modifier.weight(1f))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("تقدم الطابور")
                    Text("$current من ${booking.queueNumber}")
                }
                LinearProgressIndicator(progress = { (current.toFloat() / booking.queueNumber.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary)
                    Text("تُعرض أرقام الدور فقط دون أسماء حفاظاً على خصوصية المرضى.", style = MaterialTheme.typography.bodySmall)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Text("مراحل الموعد", style = MaterialTheme.typography.titleLarge)
                listOf("تم تأكيد الحجز", "تم تسجيل الوصول", "في انتظار الكشف", "داخل غرفة الطبيب", "اكتمل الكشف").forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                        Icon(if (index == 0) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null,
                            tint = if (index == 0) Success else MaterialTheme.colorScheme.outline)
                        Text(label)
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text("تعليمات الوصول للعيادة", style = MaterialTheme.typography.titleMedium)
                        Text("عند وصولك إلى العيادة، أبلغ الاستقبال برقم المرجع ${booking.reference} لتأكيد حضورك.")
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
