package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.core.HoursDisplay
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.presentation.components.AppBadge
import com.example.myapplication.presentation.components.BadgeTone
import com.example.myapplication.ui.theme.MyApplicationTheme

class LiveQueueManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                LiveQueueManagementScreen(
                    onDashboard = { startActivity(Intent(this, ClinicDashboardActivity::class.java)); finish() },
                    onAppointments = { startActivity(Intent(this, AppointmentManagementActivity::class.java)); finish() },
                    onAddAppointment = { startActivity(Intent(this, AddManualAppointmentActivity::class.java)) },
                    onFinance = { startActivity(Intent(this, ClinicFinanceActivity::class.java)); finish() },
                    onMore = { startActivity(Intent(this, ClinicMoreActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
private fun LiveQueueManagementScreen(
    onDashboard: () -> Unit,
    onAppointments: () -> Unit,
    onAddAppointment: () -> Unit,
    onFinance: () -> Unit,
    onMore: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val api = SupabaseDataRepository
    var visits by remember { mutableStateOf(emptyList<QueueVisit>()) }
    var saving by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var closing by remember { mutableStateOf<QueueVisit?>(null) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(lifecycle, refresh, saving) {
        if (saving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            ready = false
            while (true) {
                try {
                    visits = api.queueState()
                    ready = true
                    saved = false
                    warning = ""
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ready = false
                    warning = if (saved) "تم الحفظ، حدّث القائمة" else "تعذر تحديث الدور. راجع الاتصال وتأكد من تشغيل 005"
                }
                delay(20_000)
            }
        }
    }
    fun submit(action: suspend () -> String) {
        if (!ready || saving) return
        saving = true
        ready = false
        scope.launch {
            try {
                val message = action()
                saved = true
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, (e as? SupabaseDataException)?.message
                    ?: "تعذر تأكيد النتيجة. راجع القائمة بعد التحديث", Toast.LENGTH_LONG).show()
            } finally {
                saving = false
                refresh++
            }
        }
    }
    fun change(v: QueueVisit, action: String) = submit {
        api.changeBookingStatus(v.reference, action)
        "تم تحديث الحجز رقم " + v.number
    }
    val current = visits.firstOrNull { it.status == "in_progress" }
    val waiting = visits.filter { it.status == "checked_in" }
    val review = waiting.filter { it.review }
    val blocked = visits.firstOrNull()?.blocked.orEmpty()
    val next = waiting.firstOrNull { it.eligible }
    val enabled = ready && !saving
    val groups = listOf(
        "حاضرون من فترة سابقة أو غير معروفة" to review,
        "الحاضرون" to waiting.filterNot { it.review },
        "لم يصلوا بعد" to visits.filter { it.status in listOf("pending", "confirmed") },
        "تم تجاوزهم" to visits.filter { it.status == "skipped" }
    )
    closing?.let { v ->
        AlertDialog(onDismissRequest = { closing = null }, title = { Text("إقفال الفترة") },
            text = { Text("تسجيل عدم الحضور للغائبين فقط في فترة " + HoursDisplay.window(v.period) + "؟ سيبقى الحاضرون في القائمة.") },
            confirmButton = { TextButton(onClick = {
                closing = null
                submit { api.closeWindow(v.date, v.period) }
            }, enabled = enabled) { Text("تأكيد") } },
            dismissButton = { TextButton(onClick = { closing = null }) { Text("رجوع") } })
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(false, onDashboard, icon = { Text("▦") }, label = { Text("الرئيسية") })
                NavigationBarItem(false, onAppointments, icon = { Text("▤") }, label = { Text("الحجوزات") })
                NavigationBarItem(true, {}, icon = { Text("♟") }, label = { Text("الانتظار") })
                NavigationBarItem(false, onFinance, icon = { Text("▣") }, label = { Text("المالية") })
                NavigationBarItem(false, onMore, icon = { Text("☰") }, label = { Text("المزيد") })
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).statusBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("دور اليوم", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = onAddAppointment) { Text("حجز مباشر") }
                    TextButton(onClick = { refresh++ }, enabled = !saving) { Text("تحديث") }
                }
                if (!ready && warning.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (warning.isNotBlank()) Text(warning, color = MaterialTheme.colorScheme.error)
                if (blocked.isNotBlank()) Text(if (blocked == "break") "بين فترتين" else "العيادة مغلقة")
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(current?.let { "داخل الكشف • #" + it.number + "  " + it.name }
                            ?: if (next == null) "في انتظار الحضور" else "التالي • #" + next.number,
                            style = MaterialTheme.typography.titleLarge)
                        if (review.isNotEmpty()) Text("راجع الحاضرين أدناه قبل بدء الفترة الجديدة")
                        Button(onClick = { submit { api.advanceQueue(current?.reference) } },
                            enabled = enabled && (current != null || next != null), modifier = Modifier.fillMaxWidth()) {
                            Text(when {
                                current != null && (review.isNotEmpty() || next == null) -> "إنهاء الكشف"
                                current != null -> "إنهاء واستدعاء التالي"
                                review.isNotEmpty() -> "بدء الفترة الحالية"
                                else -> "بدء الكشف"
                            })
                        }
                        if (current != null) TextButton(onClick = { change(current, "skipped") }, enabled = enabled) {
                            Text("تخطي الكشف الجاري")
                        }
                    }
                }
            }
            groups.forEach { (title, rows) ->
                if (rows.isNotEmpty()) item { Text(title + " (" + rows.size + ")", style = MaterialTheme.typography.titleMedium) }
                rows.groupBy { it.period }.forEach { (period, group) ->
                    item { Text(HoursDisplay.window(period), color = MaterialTheme.colorScheme.primary) }
                    items(group, key = { it.reference }) { v ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("#" + v.number + "  " + v.name, style = MaterialTheme.typography.titleMedium)
                                if (v.status == "checked_in") {
                                    Text("ترتيب الانتظار " + (group.indexOf(v) + 1) + if (v.late) " • متأخر" else "")
                                    Row {
                                        if (v.review) TextButton(enabled = enabled && current == null && blocked.isEmpty(),
                                            onClick = { change(v, "in_progress") }) { Text("بدء الكشف") }
                                        TextButton(enabled = enabled, onClick = { change(v, "postpone") }) { Text("تأجيل لآخر الفترة") }
                                        TextButton(enabled = enabled, onClick = { change(v, "skipped") }) { Text("تخطي") }
                                    }
                                } else if (v.status != "skipped" || v.skipReason.isNotBlank()) {
                                    TextButton(enabled = enabled, onClick = { change(v, "checked_in") }) {
                                        Text(if (v.skipReason == "manual") "إعادة للانتظار" else "تسجيل حضور")
                                    }
                                } else Text("حجز قديم يحتاج مراجعة")
                            }
                        }
                    }
                }
            }
            items(visits.filter { it.ended && (it.status in listOf("pending","confirmed") ||
                (it.status == "skipped" && it.skipReason == "absent")) }.distinctBy { it.period }) { v ->
                OutlinedButton(onClick = { closing = v }, enabled = enabled) {
                    Text("إقفال فترة " + HoursDisplay.window(v.period))
                }
            }
        }
    }
}
