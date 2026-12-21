package com.example.myapplication.presentation.screens.clinic

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.myapplication.data.remote.SupabaseRuntime
import com.example.myapplication.data.repository.SupabaseDataRepository
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.R
import com.example.myapplication.data.repository.ClinicStatusMockRepository
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.ClinicDashboardViewModel
import com.example.myapplication.ui.theme.*
import io.flutter.embedding.android.FlutterActivity

class ClinicDashboardActivity : ComponentActivity() {
    private var clinicOpen by mutableStateOf(true)

    override fun onResume() {
        super.onResume()
        clinicOpen = ClinicStatusMockRepository.isOpen(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val vm: ClinicDashboardViewModel = viewModel()
                LaunchedEffect(Unit) {
                    runCatching {
                        ClinicStatusMockRepository.refreshFromSupabase()
                        clinicOpen = ClinicStatusMockRepository.isOpen(this@ClinicDashboardActivity)
                    }
                }
                ClinicDashboardScreen(
                    clinicName = vm.clinicName,
                    doctorName = vm.doctorName,
                    specialization = vm.specialization,
                    clinicOpen = clinicOpen,
                    vm = vm,
                    onOpen = { destination ->
                    when (destination) {
                        "المزيد" -> startActivity(Intent(this, ClinicMoreActivity::class.java))
                        "\u0625\u062F\u0627\u0631\u0629 \u0627\u0644\u0645\u0648\u0627\u0639\u064A\u062F",
                        "\u0627\u0644\u062D\u062C\u0648\u0632\u0627\u062A" -> {
                            startActivity(Intent(this, AppointmentManagementActivity::class.java))
                        }
                        "قائمة المرضى", "المرضى" -> {
                            startActivity(Intent(this, PatientsListActivity::class.java))
                        }
                        "إدارة الدور المباشر", "إدارة الدور" -> {
                            startActivity(Intent(this, LiveQueueManagementActivity::class.java))
                        }
                        "إضافة حجز", "إضافة موعد" -> {
                            startActivity(Intent(this, AddManualAppointmentActivity::class.java))
                        }
                        "المالية", "التقارير المالية" -> {
                            startActivity(Intent(this, ClinicFinanceActivity::class.java))
                        }
                        "التحليلات والتقارير" -> {
                            startActivity(
                                FlutterActivity.NewEngineIntentBuilder(ClinicAnalyticsFlutterActivity::class.java)
                                    .initialRoute("/analytics")
                                    .build(this)
                            )
                        }
                        "المساعد الذكي للعيادة" -> {
                            lifecycleScope.launch {
                                runCatching {
                                    SupabaseRuntime.refreshSessionIfNeeded()
                                    val token = SupabaseRuntime.store.accessToken().orEmpty()
                                    val userId = SupabaseRuntime.store.userId().orEmpty()
                                    val clinicId = SupabaseDataRepository.currentClinicId()
                                    require(token.isNotBlank() && userId.isNotBlank() && clinicId > 0) {
                                        "سجّل الدخول بحساب العيادة مرة أخرى."
                                    }
                                    val route = Uri.Builder()
                                        .path("/ai-assistant")
                                        .appendQueryParameter("role", "doctor")
                                        .appendQueryParameter("userId", userId)
                                        .appendQueryParameter("clinicId", clinicId.toString())
                                        .appendQueryParameter("token", token)
                                        .appendQueryParameter("baseUrl", "http://127.0.0.1:8000")
                                        .build().toString()
                                    startActivity(
                                        FlutterActivity.withNewEngine()
                                            .initialRoute(route)
                                            .build(this@ClinicDashboardActivity)
                                    )
                                }.onFailure {
                                    Toast.makeText(this@ClinicDashboardActivity, it.message ?: "تعذر فتح المساعد.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        "تقييمات العيادة" -> {
                            startActivity(Intent(this, ClinicReviewsActivity::class.java))
                        }
                        "إشعارات العيادة" -> {
                            startActivity(Intent(this, ClinicNotificationsActivity::class.java))
                        }
                        else -> Toast.makeText(this, "سيتم تنفيذ شاشة $destination لاحقاً", Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
    }
}

@Composable
fun ClinicDashboardScreen(
    clinicName: String,
    doctorName: String,
    specialization: String,
    clinicOpen: Boolean,
    onOpen: (String) -> Unit,
    vm: ClinicDashboardViewModel = viewModel()
) {
    val navigationItems = listOf(
        "الرئيسية" to "▦", "الحجوزات" to "▤", "الانتظار" to "♟",
        "المالية" to "▣", "المزيد" to "☰"
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                navigationItems.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = index == 0,
                        onClick = { if (index != 0) onOpen(item.first) },
                        icon = { Text(item.second, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(item.first, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DashboardHeader(clinicName, doctorName, specialization, clinicOpen)
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppBadge("داخل غرفة الطبيب الآن")
                        Text("دور #${vm.currentQueueNumber}", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(vm.currentPatientName, style = MaterialTheme.typography.titleLarge)
                    AppButton("إدارة الدور المباشر", { onOpen("إدارة الدور المباشر") }, Modifier.fillMaxWidth())
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DashboardMetric("المنتظرون", vm.waitingPatients.toString(), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                DashboardMetric("إجمالي اليوم", vm.totalAppointments.toString(), Modifier.weight(1f))
                DashboardMetric("المكتملة", vm.completedAppointments.toString(), Modifier.weight(1f), Success)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DashboardMetric("إيراد اليوم", "${vm.todayRevenue} ج.م", Modifier.weight(1f), Success)
                DashboardMetric("مصروفات", "${vm.todayExpenses} ج.م", Modifier.weight(1f), Error)
                DashboardMetric("صافي الربح", "${vm.todayNetProfit} ج.م", Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            }
            TextButton(onClick = { onOpen("قائمة المرضى") }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض قائمة المرضى")
            }

            TextButton(onClick = { onOpen("التحليلات والتقارير") }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض التحليلات والتقارير")
            }

            TextButton(onClick = { onOpen("تقييمات العيادة") }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض تقييمات العيادة")
            }

            TextButton(onClick = { onOpen("إشعارات العيادة") }, modifier = Modifier.fillMaxWidth()) {
                Text("عرض إشعارات العيادة")
            }

            Text("إجراءات سريعة", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAction("إدارة الدور", "♟", Modifier.weight(1f)) { onOpen("إدارة الدور") }
                QuickAction("إضافة حجز", "+", Modifier.weight(1f)) { onOpen("إضافة حجز") }
                QuickAction("إدارة المواعيد", "▤", Modifier.weight(1f)) { onOpen("إدارة المواعيد") }
                QuickAction("التقارير المالية", "▣", Modifier.weight(1f)) { onOpen("التقارير المالية") }
            }

            AppCard(Modifier.fillMaxWidth(), onClick = { onOpen("المساعد الذكي للعيادة") }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(Modifier.size(44.dp), shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("✦", color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("المساعد الذكي للعيادة", style = MaterialTheme.typography.titleMedium)
                        Text("تحليل الأداء المالي وتوصيات تقليل الانتظار",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("‹", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.headlineLarge)
                }
            }

            AppCard(Modifier.fillMaxWidth()) {
                Text("المواعيد القادمة", style = MaterialTheme.typography.titleLarge)
                vm.upcomingAppointments.forEachIndexed { index, appointment ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${appointment.patientName} (دور #${appointment.queueNumber})",
                                style = MaterialTheme.typography.titleSmall)
                            Text("${appointment.time} • ${appointment.source}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AppBadge(appointment.status,
                            tone = if (index == 0) BadgeTone.Warning else BadgeTone.Neutral)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardHeader(clinicName: String, doctorName: String, specialization: String, clinicOpen: Boolean) {

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.clinic_logo), "شعار ClinicCare", Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(clinicName, style = MaterialTheme.typography.titleMedium)
            Text("$doctorName • التخصص: $specialization", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

        }
        AppBadge(if (clinicOpen) "مفتوحة" else "مغلقة", tone = if (clinicOpen) BadgeTone.Success else BadgeTone.Warning)
    }
}

@Composable
private fun DashboardMetric(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    AppCard(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor,
                textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun QuickAction(title: String, symbol: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().heightIn(min = 66.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            Text(title, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}
