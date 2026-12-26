package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
import com.example.myapplication.presentation.navigation.AgentFlutterLauncher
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
                    onReview = { startActivity(Intent(this, ReviewActivity::class.java).putExtra("reference", it.reference)) },
                    onHome = { startActivity(Intent(this, PatientHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() },
                    onSearch = { startActivity(Intent(this, ClinicSearchActivity::class.java)); finish() },
                    onAssistant = { AgentFlutterLauncher.launchPatientAssistant(this) },
                    onProfile = { startActivity(Intent(this, PatientProfileActivity::class.java)); finish() }
                )
            }
        }
    }
}

@Composable
fun MyAppointmentsScreen(
    onTrack: (PatientBooking) -> Unit,
    onDetails: (PatientBooking) -> Unit,
    onReview: (PatientBooking) -> Unit,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onAssistant: () -> Unit = {},
    onProfile: () -> Unit = {},
    dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    RefreshBookingsOnReturn()
    var tab by remember { mutableIntStateOf(0) }
    var pendingCancel by remember { mutableStateOf<PatientBooking?>(null) }
    val statuses = listOf("Upcoming", "Completed", "Cancelled", "NoShow")
    val labels = listOf("القادمة", "المكتملة", "الملغاة", "لم يحضر")
    val bookings = dataVm.bookingItems
    val filtered = bookings.filter { it.status == statuses[tab] }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("حجوزاتي", onBack = onHome) } },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(false, onHome, icon = { Icon(Icons.Outlined.Home, null) }, label = { Text("الرئيسية") })
                NavigationBarItem(false, onSearch, icon = { Icon(Icons.Outlined.Search, null) }, label = { Text("العيادات") })
                NavigationBarItem(true, {}, icon = { Icon(Icons.Outlined.CalendarMonth, null) }, label = { Text("حجوزاتي") })
                NavigationBarItem(false, onAssistant, icon = { Icon(Icons.Outlined.AutoAwesome, null) }, label = { Text("المساعد") })
                NavigationBarItem(false, onProfile, icon = { Icon(Icons.Outlined.Person, null) }, label = { Text("حسابي") })
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            TabRow(selectedTabIndex = tab) {
                labels.forEachIndexed { index, label ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text("$label (${bookings.count { it.status == statuses[index] }})") })
                }
            }
            
            dataVm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                if (filtered.isEmpty()) item { Text("لا توجد حجوزات في هذه القائمة") }
                items(filtered, key = { it.reference }) { booking ->
                    val clinic = dataVm.clinicItems.find { it.id == booking.clinicId }
                    AppCard(Modifier.fillMaxWidth()) {
                        Text(clinic?.doctor ?: "العيادة", style = MaterialTheme.typography.titleLarge)
                        Text("${booking.date} • ${booking.period}")
                        Text("${clinic?.price ?: 0} ج.م")
                        AppBadge(when (booking.status) { "NoShow" -> "لم يحضر"; "Upcoming" -> if (booking.databaseStatus == "skipped") "تم تجاوز دورك • راجع الاستقبال" else "دورك #${booking.queueNumber}"; "Completed" -> "مكتمل"; else -> "ملغي" },
                            tone = when (booking.status) { "Upcoming" -> BadgeTone.Primary; "Completed" -> BadgeTone.Success; else -> BadgeTone.Error })
                        if (booking.cancellation.isNotBlank()) Text(booking.cancellation)
                        if (booking.status == "Upcoming") {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                                AppButton("تتبع الدور", { onTrack(booking) }, Modifier.weight(1f))
                                if (booking.canCancel) AppButton("إلغاء الحجز", { pendingCancel = booking }, Modifier.weight(1f), outlined = true, enabled = !dataVm.loading)
                            }
                        } else if (booking.status == "Completed") {
                            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                                AppButton("عرض التفاصيل", { onDetails(booking) }, Modifier.weight(1f), outlined = true)
                                AppButton(if (dataVm.hasReview(booking.reference)) "تم التقييم" else "اكتب تقييم", { onReview(booking) }, Modifier.weight(1f), enabled = !dataVm.hasReview(booking.reference))
                            }
                        }
                    }
                }
            }
        }
    }
    pendingCancel?.let { booking ->
        val doctor = dataVm.clinicItems.find { it.id == booking.clinicId }?.doctor.orEmpty()
        com.example.myapplication.presentation.components.CancelBookingDialog(
            doctor + " • " + booking.date + " • " + booking.period + "\n" + booking.reference,
            false, { pendingCancel = null }) { dataVm.cancelBooking(booking.reference, it.ifBlank { null }) }
    }
}
