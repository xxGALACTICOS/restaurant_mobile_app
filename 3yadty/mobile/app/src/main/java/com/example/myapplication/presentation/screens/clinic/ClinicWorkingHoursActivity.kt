package com.example.myapplication.presentation.screens.clinic

import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import com.example.myapplication.data.repository.SupabaseDataRepository
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.core.InputValidation
import java.util.Calendar

private val HoursPrimary = Color(0xFF0D9488)
private val HoursBackground = Color(0xFFF6F8FC)
private val HoursBorder = Color(0xFFE2E8F0)
private val HoursMuted = Color(0xFF64748B)

private data class ClinicDay(
    val name: String,
    val enabled: Boolean,
    val start: String,
    val end: String
)

class ClinicWorkingHoursActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicWorkingHoursScreen(onBack = { finish() }, onSaved = { finish() })
            }
        }
    }
}

@Composable
private fun ClinicWorkingHoursScreen(onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dayNames = listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")
    var clinicId by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var days by remember { mutableStateOf(dayNames.mapIndexed { index, name ->
        ClinicDay(name, index != 6, "13:00", if (index == 5) "20:00" else "22:00")
    }) }
    var temporaryClosure by remember { mutableStateOf(false) }
    var dailyLimit by remember { mutableStateOf("25") }
    var breakStart by remember { mutableStateOf("18:00") }
    var breakEnd by remember { mutableStateOf("18:30") }

    LaunchedEffect(Unit) {
        runCatching {
            val id = SupabaseDataRepository.currentClinicId()
            clinicId = id
            SupabaseDataRepository.clinicSettings(id)?.let { settings ->
                temporaryClosure = settings["temporary_closure"] as? Boolean ?: false
                dailyLimit = settings["daily_limit"]?.toString() ?: "25"
                breakStart = settings["break_start"]?.toString()?.take(5) ?: "18:00"
                breakEnd = settings["break_end"]?.toString()?.take(5) ?: "18:30"
            }
            val hours = SupabaseDataRepository.workingHours(id).associateBy {
                (it["weekday"] as? Number)?.toInt() ?: it["weekday"]?.toString()?.toIntOrNull() ?: -1
            }
            days = dayNames.mapIndexed { index, name ->
                val row = hours[index]
                ClinicDay(name, row?.get("enabled") as? Boolean ?: (index != 6),
                    row?.get("start_time")?.toString()?.take(5) ?: "13:00",
                    row?.get("end_time")?.toString()?.take(5) ?: if (index == 5) "20:00" else "22:00")
            }
        }.onFailure { saveError = it.message ?: "تعذر تحميل مواعيد العمل." }
        loaded = true
    }

    fun chooseTime(initial: String, onSelected: (String) -> Unit) {
        val parts = initial.split(":")
        val hour = (parts.getOrNull(0)?.toIntOrNull() ?: 13).coerceIn(0, 23)
        val minute = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
        TimePickerDialog(
            context,
            { _, selectedHour, selectedMinute ->
                onSelected(String.format(java.util.Locale.US, "%02d:%02d", selectedHour, selectedMinute))
            },
            hour,
            minute,
            false
        ).show()
    }

    fun displayTime(value: String): String {
        val parts = value.split(":")
        val hour = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 23)
        val minute = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
        val suffix = if (hour < 12) "ص" else "م"
        val shownHour = when (val h = hour % 12) { 0 -> 12; else -> h }
        return String.format(java.util.Locale.US, "%02d:%02d %s", shownHour, minute, suffix)
    }

    Scaffold(
        containerColor = HoursBackground,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, HoursBorder)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Text("→", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF0F172A))
                    }
                    Text(
                        "مواعيد العمل والطاقة الاستيعابية",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0F172A)
                    )
                }
            }
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, HoursBorder)
            ) {
                Button(
                    onClick = {
                        val limit = dailyLimit.toIntOrNull()
                        val invalidBreak = !InputValidation.isValidTime(breakStart) ||
                            !InputValidation.isValidTime(breakEnd) || breakStart >= breakEnd
                        val invalidDay = days.any { day ->
                            day.enabled && (
                                !InputValidation.isValidTime(day.start) ||
                                !InputValidation.isValidTime(day.end) ||
                                day.start >= day.end
                            )
                        }
                        if (!loaded || clinicId == null) {
                            saveError = "تعذر تحميل بيانات العيادة. ارجع للشاشة وحاول تحميلها مرة أخرى."
                        } else if (limit == null || limit !in 1..200 || invalidBreak || invalidDay) {
                            saveError = "راجع عدد الحجوزات، وتأكد أن وقت البداية قبل النهاية وأن فترة الراحة صحيحة."
                        } else {
                            loading = true
                            saveError = null
                            scope.launch {
                                try {
                                    val hoursPayload = days.mapIndexed { index, day ->
                                        mapOf(
                                            "weekday" to index,
                                            "enabled" to day.enabled,
                                            "start_time" to day.start,
                                            "end_time" to day.end
                                        )
                                    }
                                    SupabaseDataRepository.saveClinicSchedule(
                                        hoursPayload, temporaryClosure, limit, breakStart, breakEnd
                                    )
                                    Toast.makeText(context, "تم حفظ جدول العمل بنجاح.", Toast.LENGTH_SHORT).show()
                                    onSaved()
                                } catch (error: Exception) {
                                    saveError = error.message ?: "تعذر حفظ جدول العمل."
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = loaded && clinicId != null && !loading,
                    colors = ButtonDefaults.buttonColors(containerColor = HoursPrimary)
                ) {
                    Text(if (loading) "جارٍ الحفظ..." else "حفظ جدول العمل", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, HoursBorder)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("إغلاق مؤقت للعيادة", fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                            Text("إيقاف الحجوزات الجديدة مؤقتاً", style = MaterialTheme.typography.bodySmall, color = HoursMuted)
                        }
                        Switch(checked = temporaryClosure, onCheckedChange = { temporaryClosure = it })
                    }
                    HorizontalDivider(color = HoursBorder)
                    OutlinedTextField(
                        value = dailyLimit,
                        onValueChange = { dailyLimit = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("أقصى عدد حجوزات يومياً") },
                        singleLine = true
                    )
                    Text("فترة الراحة اليومية", fontWeight = FontWeight.Medium, color = Color(0xFF0F172A))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { chooseTime(breakStart) { breakStart = it } },
                            modifier = Modifier.weight(1f)
                        ) { Text(displayTime(breakStart)) }
                        OutlinedButton(
                            onClick = { chooseTime(breakEnd) { breakEnd = it } },
                            modifier = Modifier.weight(1f)
                        ) { Text(displayTime(breakEnd)) }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, HoursBorder)
            ) {
                Column {
                    days.forEachIndexed { index, day ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable(enabled = day.enabled) {
                                    chooseTime(day.start) { newStart ->
                                        days = days.toMutableList().also { it[index] = it[index].copy(start = newStart) }
                                        chooseTime(day.end) { newEnd ->
                                            days = days.toMutableList().also { it[index] = it[index].copy(end = newEnd) }
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(day.name, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                                Text(
                                    if (day.enabled) "${displayTime(day.start)} – ${displayTime(day.end)}"
                                    else "إجازة أسبوعية",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (day.enabled) HoursPrimary else HoursMuted
                                )
                                if (day.enabled) {
                                    Text("اضغط لتعديل المواعيد", style = MaterialTheme.typography.labelSmall, color = HoursMuted)
                                }
                            }
                            Switch(
                                checked = day.enabled,
                                onCheckedChange = { checked ->
                                    days = days.toMutableList().also { it[index] = it[index].copy(enabled = checked) }
                                }
                            )
                        }
                        if (index != days.lastIndex) HorizontalDivider(color = HoursBorder)
                    }
                }
            }
            Text(
                "يمكنك تفعيل أو إيقاف أي يوم، والضغط على اليوم لتعديل وقت بداية ونهاية العمل.",
                style = MaterialTheme.typography.bodySmall,
                color = HoursMuted
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
