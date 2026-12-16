package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.PatientBooking
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class MyAppointmentsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                MyAppointmentsScreen(
                    onTrack = { startActivity(Intent(this, LiveQueueActivity::class.java).putExtra("reference", it.reference)) },
                    onDetails = { startActivity(Intent(this, ClinicDetailsActivity::class.java).putExtra("clinic_id", it.clinicId)) },
                    onReview = { Toast.makeText(this, "سيتم تنفيذ التقييمات لاحقاً", Toast.LENGTH_SHORT).show() },
                    onHome = { startActivity(Intent(this, PatientHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() },
                    onSearch = { startActivity(Intent(this, ClinicSearchActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
fun MyAppointmentsScreen(onTrack: (PatientBooking) -> Unit, onDetails: (PatientBooking) -> Unit, onReview: () -> Unit, onHome: () -> Unit, onSearch: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var pendingCancel by remember { mutableStateOf<PatientBooking?>(null) }
    val statuses = listOf("Upcoming", "Completed", "Cancelled")
    val labels = listOf("القادمة", "المكتملة", "الملغاة")
    val bookings = MockBookings.items
    val filtered = bookings.filter { it.status == statuses[tab] }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("حجوزاتي", onBack = onHome) } },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(false, onHome, icon = { Text("⌂") }, label = { Text("الرئيسية") })
                NavigationBarItem(false, onSearch, icon = { Text("⌕") }, label = { Text("العيادات") })
                NavigationBarItem(true, {}, icon = { Text("▤") }, label = { Text("حجوزاتي") })
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            TabRow(selectedTabIndex = tab) {
                labels.forEachIndexed { index, label ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text("$label (${bookings.count { it.status == statuses[index] }})") })
                }
            }
            AppBadge("حجوزات تجريبية")
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                if (filtered.isEmpty()) item { Text("لا توجد حجوزات في هذه القائمة") }
                items(filtered, key = { it.reference }) { booking ->
                    val clinic = MockClinics.items.find { it.id == booking.clinicId }
                    AppCard(Modifier.fillMaxWidth()) {
                        Text(clinic?.doctor ?: "العيادة", style = MaterialTheme.typography.titleLarge)
                        Text("${booking.date} • ${booking.period}")
                        Text("${clinic?.price ?: 0} ج.م")
                        AppBadge(when (booking.status) { "Upcoming" -> "دورك #${booking.queueNumber}"; "Completed" -> "مكتمل"; else -> "ملغي" },
                            tone = when (booking.status) { "Upcoming" -> BadgeTone.Primary; "Completed" -> BadgeTone.Success; else -> BadgeTone.Error })
                        if (booking.status == "Upcoming") {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                                AppButton("تتبع الدور", { onTrack(booking) }, Modifier.weight(1f))
                                AppButton("إلغاء الحجز", { pendingCancel = booking }, Modifier.weight(1f), outlined = true)
                            }
                        } else if (booking.status == "Completed") {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                                AppButton("عرض التفاصيل", { onDetails(booking) }, Modifier.weight(1f), outlined = true)
                                AppButton("اكتب تقييم", onReview, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    pendingCancel?.let { booking ->
        AlertDialog(onDismissRequest = { pendingCancel = null }, title = { Text("إلغاء الحجز") },
            text = { Text("هل تريد إلغاء هذا الحجز التجريبي؟") },
            confirmButton = { TextButton(onClick = { MockBookings.cancel(booking.reference); pendingCancel = null }) { Text("تأكيد الإلغاء") } },
            dismissButton = { TextButton(onClick = { pendingCancel = null }) { Text("رجوع") } })
    }
}
