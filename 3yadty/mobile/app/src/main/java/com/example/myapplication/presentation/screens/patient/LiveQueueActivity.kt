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
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.data.remote.SupabaseRuntime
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
import com.example.myapplication.presentation.navigation.AgentFlutterLauncher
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
                        AgentFlutterLauncher.launchPatientAssistant(this)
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
    RefreshBookingsOnReturn()
    val clinic = dataVm.clinicItems.find { it.id == booking.clinicId }
    val state = rememberQueueInfo(booking.reference)
    val queueInfo = state.info
    val currentBooking = booking.copy(
        databaseStatus = queueInfo?.get("status") as? String ?: booking.databaseStatus,
        queueNumber = (queueInfo?.get("queue_number") as? Number)?.toInt() ?: booking.queueNumber)
    val current = (queueInfo?.get("current") as? Number)?.toInt() ?: 0
    val ahead = (queueInfo?.get("ahead") as? Number)?.toInt()
        ?.takeIf { currentBooking.databaseStatus in listOf("checked_in", "pending", "confirmed") }
    val waitingMinutes = (queueInfo?.get("waiting_minutes") as? Number)?.toInt() ?: -1
    val waitingText = if (waitingMinutes >= 0) "حوالي $waitingMinutes د" else "غير متاح"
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
                }
                AppBadge("المرجع: ${currentBooking.reference}")
                Text("${currentBooking.date} • ${currentBooking.period}", style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(state.message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { state.version++ }, enabled = !state.loading) { Text("تحديث") }
            }
            if (currentBooking.databaseStatus in listOf("pending", "confirmed") && current > 0 && waitingMinutes in 0..25) {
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
                        QueueMetric("مرضى قبلك", ahead?.toString() ?: "—", Modifier.weight(1f))
                        QueueMetric("وقت الانتظار", waitingText, Modifier.weight(1f))
                    }
                }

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
                if (status in listOf("cancelled", "skipped", "no_show")) {
                    Text(queueLabel(status))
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

internal fun queueLabel(status: String) = when (status) {
    "skipped" -> "تم تجاوز دورك. سجّل حضورك عند الاستقبال"
    "no_show" -> "سُجّل عدم الحضور"
    "cancelled" -> "تم إلغاء الحجز"
    "completed" -> "اكتمل الكشف"
    "in_progress" -> "داخل الكشف"
    "checked_in" -> "تم تسجيل حضورك"
    else -> "بانتظار تسجيل الحضور"
}

internal class PatientQueueState {
    var info by mutableStateOf<Map<String, Any?>?>(null)
    var version by mutableStateOf(0)
    var loading by mutableStateOf(false)
    var message by mutableStateOf("جارٍ تحميل الدور")
}

@Composable
internal fun rememberQueueInfo(reference: String?): PatientQueueState {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val user = SupabaseRuntime.store.userId()
    val state = remember(user, reference) { PatientQueueState() }
    LaunchedEffect(lifecycle, user, reference, state.version) {
        if (user == null || reference == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (SupabaseRuntime.store.userId() == user) {
                state.loading = true
                try {
                    val info = SupabaseDataRepository.bookingQueueInfo(reference)
                    if (SupabaseRuntime.store.userId() != user) break
                    state.info = info
                    state.message = "آخر تحديث " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    state.info = null
                    state.message = "تعذر تحديث الدور. " + state.message.substringAfter("تعذر تحديث الدور. ").takeIf { it.startsWith("آخر") }.orEmpty()
                } finally {
                    state.loading = false
                }
                delay(30_000)
            }
            state.info = null
        }
    }
    return state
}
