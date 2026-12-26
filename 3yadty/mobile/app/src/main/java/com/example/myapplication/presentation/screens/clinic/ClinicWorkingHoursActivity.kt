package com.example.myapplication.presentation.screens.clinic

import com.example.myapplication.core.HoursDisplay
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.SupabaseDataRepository as Api
import com.example.myapplication.presentation.components.AppTopBar
import com.example.myapplication.ui.theme.MyApplicationTheme
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class ClinicWorkingHoursActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MyApplicationTheme { ClinicWorkingHoursScreen { finish() } } }
    }
}

@Composable
private fun ClinicWorkingHoursScreen(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var week by remember { mutableStateOf<List<Shift>>(emptyList()) }
    var holidays by remember { mutableStateOf<List<String>>(emptyList()) }
    var closed by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(true) }
    var limit by remember { mutableStateOf("25") }
    var minutes by remember { mutableStateOf("10") }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var affected by remember { mutableIntStateOf(0) }
    val today = remember { Calendar.getInstance(TimeZone.getTimeZone("Africa/Cairo")) }
    val isoToday = String.format(Locale.US, "%tF", today)
    LaunchedEffect(reload) {
        busy = true
        error = null
        try {
            val id = Api.currentClinicId()
            val settings = Api.clinicSettings(id)
            val hours = Api.workingHours(id)
            closed = settings?.get("temporary_closure") == true
            open = settings?.get("is_open") != false
            limit = ((settings?.get("daily_limit") as? Number)?.toInt() ?: 25).toString()
            minutes = ((settings?.get("average_visit_minutes") as? Number)?.toInt() ?: 10).toString()
            holidays = (settings?.get("holidays") as? List<*>)?.filterIsInstance<String>()
                ?.filter { it >= isoToday }?.sorted().orEmpty()
            week = Shift.week(hours)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "تعذر تحميل جدول العيادة" }
        finally { busy = false }
    }

    fun save(confirm: Boolean) {
        if (busy) return
        busy = true
        error = null
        affected = 0
        val payload = week.map { it.payload() }
        val maxVisits = limit.toInt()
        val duration = minutes.toInt()
        val pauseBookings = closed
        val dates = holidays
        scope.launch {
            try {
                affected = Api.saveClinicSchedule(payload, pauseBookings, maxVisits, duration, dates, confirm)
                if (affected == 0) {
                    Toast.makeText(context, "تم حفظ جدول العيادة", Toast.LENGTH_SHORT).show()
                    close()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "تعذر حفظ الجدول. راجع الاتصال وحاول مرة أخرى." }
            finally { busy = false }
        }
    }

    if (affected > 0) AlertDialog(
        onDismissRequest = { affected = 0 },
        title = { Text("مراجعة الحجوزات الحالية") },
        text = { Text("في الأيام المتأثرة بالتغيير $affected حجز نشط. المواعيد الحالية هتفضل زي ما هي. راجعها وتواصل مع المرضى لو محتاجة تغيير.") },
        confirmButton = { TextButton(onClick = { save(true) }) { Text("حفظ مع إبقاء الحجوزات") } },
        dismissButton = { TextButton(onClick = { affected = 0 }) { Text("رجوع") } }
    )
    val invalid = week.firstOrNull { !it.valid }
    val issue = when {
        invalid != null -> "راجع مواعيد يوم ${invalid.name}"
        (limit.toIntOrNull() ?: 0) !in 1..1000 -> "الحد اليومي من 1 إلى 1000"
        (minutes.toIntOrNull() ?: 0) !in 1..1440 -> "مدة الكشف من 1 إلى 1440 دقيقة"
        else -> null
    }
    Scaffold(
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("ساعات العمل", onBack = close) } },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    (error ?: issue)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (week.isEmpty()) {
                        if (!busy) Button({ reload++ }) { Text("إعادة المحاولة") }
                    } else Button({ save(false) }, Modifier.fillMaxWidth(), enabled = !busy && issue == null) {
                        Text(if (busy) "جارٍ الحفظ…" else "حفظ التغييرات")
                    }
                }
            }
        }
    ) { padding ->
        if (busy) LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
        if (week.isNotEmpty() && !busy) Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScheduleCard {
                Toggle("إغلاق مؤقت", closed) { closed = it }
                if (!open) Text("الحجز متوقف من إعدادات العيادة. فعّل استقبال الحجوزات من هناك.")
                if (closed) Text("يتوقف الحجز الجديد لكل التواريخ حتى إعادة الفتح. استخدم الإجازات لإغلاق يوم واحد.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("الحد اليومي", limit, Modifier.weight(1f)) { limit = it }
                    NumberField("دقائق الكشف", minutes, Modifier.weight(1f)) { minutes = it }
                }
            }
            ScheduleCard {
                Text("إجازات بتاريخ محدد", style = MaterialTheme.typography.titleMedium)
                holidays.forEach { date ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(date, Modifier.weight(1f))
                        TextButton({ holidays = holidays - date }) { Text("إزالة") }
                    }
                }
                OutlinedButton({
                    DatePickerDialog(context, { _, y, m, d ->
                        val date = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                        if (date >= isoToday) holidays = (holidays + date).distinct().sorted()
                        else Toast.makeText(context, "اختر اليوم أو تاريخًا قادمًا", Toast.LENGTH_SHORT).show()
                    }, today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH)).show()
                }) { Text("إضافة إجازة") }
            }
            Text("الأسبوع بتوقيت القاهرة", style = MaterialTheme.typography.titleLarge)
            week.forEach { day ->
                fun update(value: Shift) { week = week.map { if (it.day == day.day) value else it } }
                ScheduleCard {
                    Toggle(day.name, day.enabled) { update(if (!it && day.start >= day.end) Shift(day.day, false) else day.copy(enabled = it)) }
                    if (day.enabled) {
                        TimePair(day.start, day.end) { a, b -> update(day.copy(start = a, end = b)) }
                        Toggle("استراحة", day.pause) { update(day.copy(pause = it)) }
                        if (day.pause) TimePair(day.from, day.until) { a, b -> update(day.copy(from = a, until = b)) }
                        if (!day.valid) Text("النهاية بعد البداية، والاستراحة داخل الدوام ولا تغطيه بالكامل.",
                            color = MaterialTheme.colorScheme.error)
                        TextButton({
                            week = week.copyHours(day)
                            Toast.makeText(context, "تم النسخ لأيام العمل. احفظ لتطبيق التغيير.", Toast.LENGTH_SHORT).show()
                        }, enabled = day.valid) { Text("نسخ لباقي أيام العمل") }
                    } else Text("إجازة أسبوعية")
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun Toggle(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked, change)
    }
}

@Composable
private fun NumberField(title: String, value: String, modifier: Modifier, change: (String) -> Unit) {
    OutlinedTextField(value, { change(it.filter(Char::isDigit).take(4)) }, modifier,
        label = { Text(title) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun TimePair(start: String, end: String, change: (String, String) -> Unit) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(start, end).forEachIndexed { i, value ->
            OutlinedButton({
                TimePickerDialog(context, { _, h, m ->
                    val time = String.format(Locale.US, "%02d:%02d", h, m)
                    if (i == 0) change(time, end) else change(start, time)
                }, value.take(2).toInt(), value.takeLast(2).toInt(), false).show()
            }, Modifier.weight(1f)) { Text((if (i == 0) "من " else "إلى ") + HoursDisplay.time(value)) }
        }
    }
}
