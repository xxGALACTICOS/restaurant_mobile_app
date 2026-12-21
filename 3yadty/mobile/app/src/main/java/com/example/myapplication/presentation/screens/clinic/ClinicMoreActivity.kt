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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicStatusMockRepository
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.remote.SupabaseRuntime
import com.example.myapplication.presentation.screens.auth.LoginActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.myapplication.ui.theme.MyApplicationTheme
import io.flutter.embedding.android.FlutterActivity

private val MorePrimary = Color(0xFF0D9488)
private val MoreBackground = Color(0xFFF6F8FC)
private val MoreBorder = Color(0xFFE2E8F0)
private val MoreMuted = Color(0xFF64748B)

class ClinicMoreActivity : ComponentActivity() {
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
                var clinicName by remember { mutableStateOf("العيادة") }
                var doctorName by remember { mutableStateOf("الطبيب") }
                var specialization by remember { mutableStateOf("") }
                LaunchedEffect(Unit) {
                    runCatching {
                        val id = SupabaseDataRepository.currentClinicId()
                        val clinic = SupabaseDataRepository.clinic(id)
                        clinicName = clinic?.get("name")?.toString().orEmpty().ifBlank { "العيادة" }
                        doctorName = clinic?.get("doctor_name")?.toString().orEmpty().ifBlank { "الطبيب" }
                        specialization = clinic?.get("specialty")?.toString().orEmpty()
                        ClinicStatusMockRepository.refreshFromSupabase()
                        clinicOpen = ClinicStatusMockRepository.isOpen(this@ClinicMoreActivity)
                    }
                }
                ClinicMoreScreen(
                    clinicName = clinicName,
                    doctorName = doctorName,
                    specialization = specialization,
                    isOpen = clinicOpen,
                    onBack = { finish() },
                    onOpen = { destination ->
                        when (destination) {
                            "المرضى" -> startActivity(Intent(this, PatientsListActivity::class.java))
                            "التحليلات والتقارير" -> startActivity(
                                FlutterActivity.NewEngineIntentBuilder(ClinicAnalyticsFlutterActivity::class.java).initialRoute("/analytics").build(this)
                            )
                            "المساعد الذكي للعيادة" -> lifecycleScope.launch {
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
                                    startActivity(FlutterActivity.withNewEngine().initialRoute(route).build(this@ClinicMoreActivity))
                                }.onFailure {
                                    Toast.makeText(this@ClinicMoreActivity, it.message ?: "تعذر فتح المساعد.", Toast.LENGTH_LONG).show()
                                }
                            }
                            "تقييمات العيادة" -> startActivity(Intent(this, ClinicReviewsActivity::class.java))
                            "الإعدادات" -> startActivity(Intent(this, ClinicSettingsActivity::class.java))
                            "ساعات العمل" -> startActivity(Intent(this, ClinicWorkingHoursActivity::class.java))
                            "الإشعارات" -> startActivity(Intent(this, ClinicNotificationsActivity::class.java))
                            "الدعم والمساعدة" -> startActivity(Intent(this, ClinicSupportActivity::class.java))
                            "الرئيسية" -> {
                                startActivity(Intent(this, ClinicDashboardActivity::class.java))
                                finish()
                            }
                            "الحجوزات" -> startActivity(Intent(this, AppointmentManagementActivity::class.java))
                            "الانتظار" -> startActivity(Intent(this, LiveQueueManagementActivity::class.java))
                            "المالية" -> startActivity(Intent(this, ClinicFinanceActivity::class.java))
                            else -> Toast.makeText(this, "سيتم تنفيذ $destination لاحقاً", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onLogout = {
                        SupabaseRuntime.store.clear()
                        startActivity(Intent(this, LoginActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        })
                        finish()
                    }
                )
            }
        }
    }
}

private data class MoreMenuItem(val title: String, val symbol: String)

@Composable
private fun ClinicMoreScreen(
    clinicName: String,
    doctorName: String,
    specialization: String,
    isOpen: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onLogout: () -> Unit
) {
    val menuItems = listOf(
        MoreMenuItem("المرضى", "♟"),
        MoreMenuItem("التحليلات والتقارير", "▥"),
        MoreMenuItem("المساعد الذكي للعيادة", "✦"),
        MoreMenuItem("تقييمات العيادة", "★"),
        MoreMenuItem("الإعدادات", "⚙"),
        MoreMenuItem("ساعات العمل", "◷"),
        MoreMenuItem("الإشعارات", "♢"),
        MoreMenuItem("الدعم والمساعدة", "?")
    )

    Scaffold(
        containerColor = MoreBackground,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, MoreBorder)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("المزيد", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A))
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                val items = listOf(
                    Triple("الرئيسية", "▦", false),
                    Triple("الحجوزات", "▤", false),
                    Triple("الانتظار", "♟", false),
                    Triple("المالية", "▣", false),
                    Triple("المزيد", "☰", true)
                )
                items.forEach { (label, symbol, selected) ->
                    NavigationBarItem(
                        selected = selected,
                        onClick = { if (!selected) onOpen(label) },
                        icon = { Text(symbol, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ClinicProfileCard(clinicName, doctorName, specialization, isOpen)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, MoreBorder)
            ) {
                Column {
                    menuItems.forEachIndexed { index, item ->
                        MoreMenuRow(item = item) {
                            if (item.title == "الدعم والمساعدة") onOpen(item.title)
                            else onOpen(item.title)
                        }
                        if (index != menuItems.lastIndex) {
                            HorizontalDivider(color = MoreBorder, thickness = 0.7.dp)
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFB91C1C)),
                border = BorderStroke(1.dp, Color(0xFFFECACA))
            ) {
                Text("تسجيل الخروج", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text("⇥", style = MaterialTheme.typography.titleLarge)
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ClinicProfileCard(clinicName: String, doctorName: String, specialization: String, isOpen: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, MoreBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(54.dp),
                shape = CircleShape,
                color = Color(0xFFCCFBF1)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("✚", color = MorePrimary, style = MaterialTheme.typography.headlineMedium)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(clinicName, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                Text("$doctorName • $specialization", style = MaterialTheme.typography.bodySmall,
                    color = MoreMuted)
            }
            Surface(color = if (isOpen) Color(0xFFDCFCE7) else Color(0xFFFEE2E2), shape = RoundedCornerShape(50)) {
                Text(if (isOpen) "مفتوحة" else "مغلقة", modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall, color = if (isOpen) Color(0xFF166534) else Color(0xFF991B1B))
            }
        }
    }
}

@Composable
private fun MoreMenuRow(item: MoreMenuItem, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF0FDFA)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(item.symbol, color = MorePrimary, style = MaterialTheme.typography.titleMedium)
                }
            }
            Text(item.title, modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = Color(0xFF0F172A))
            Text("‹", color = MoreMuted, style = MaterialTheme.typography.headlineSmall)
        }
    }
}
