package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.data.repository.*
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.patient.PatientHomeViewModel
import com.example.myapplication.ui.theme.*
import io.flutter.embedding.android.FlutterActivity

class PatientHomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val vm: PatientHomeViewModel = viewModel()
                PatientHomeScreen(vm = vm, onOpen = { title ->
                    when (title) {
                        "الإشعارات" -> startActivity(Intent(this, NotificationsActivity::class.java))
                        "المساعد" -> startActivity(
                            FlutterActivity.withNewEngine()
                                .initialRoute("/patient-ai-assistant")
                                .build(this)
                        )
                        "حسابي" -> startActivity(Intent(this, PatientProfileActivity::class.java))
                        "حجوزاتي" -> startActivity(Intent(this, MyAppointmentsActivity::class.java))
                        "متابعة الدور" -> {
                            val booking = PatientRepositories.bookings.items.lastOrNull { it.status == "Upcoming" }
                            if (booking != null) startActivity(Intent(this, LiveQueueActivity::class.java).putExtra("reference", booking.reference))
                        }
                        "البحث", "العيادات", "عرض العيادات", "الفلاتر" -> startActivity(
                            Intent(this, ClinicSearchActivity::class.java).putExtra("query", vm.query).putExtra("specialty", vm.specialty)
                                .putExtra("show_filters", title == "الفلاتر"))
                        else -> {
                            val clinic = PatientRepositories.clinics.items.find { it.name == title }
                            if (clinic != null) startActivity(Intent(this, ClinicDetailsActivity::class.java).putExtra("clinic_id", clinic.id))
                            else Toast.makeText(this, "سيتم تنفيذ: " + title, Toast.LENGTH_SHORT).show()
                        }
                    }
                })
            }
        }
    }
}

@Composable
fun PatientHomeScreen(onOpen: (String) -> Unit, vm: PatientHomeViewModel = viewModel(), dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val booking = dataVm.bookingItems.lastOrNull { it.status == "Upcoming" }
    val clinic = dataVm.clinicItems.find { it.id == booking?.clinicId }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(Dimens.Medium),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    PatientAvatar(dataVm.name, Modifier)
                    Column(Modifier.weight(1f)) {
                        Text("أهلاً يا " + dataVm.name.substringBefore(" "), style = MaterialTheme.typography.titleLarge)
                        Text("المعادي، القاهرة (تجريبي)", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onOpen("الإشعارات") }) { Icon(Icons.Outlined.Notifications, "الإشعارات") }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                listOf("الرئيسية", "العيادات", "حجوزاتي", "المساعد", "حسابي").forEachIndexed { index, label ->
                    NavigationBarItem(selected = index == 0, onClick = { if (index != 0) onOpen(label) },
                        icon = { Icon(patientNavIcons[index], null) },
                        label = { Text(label) })
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Large)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                Box(Modifier.weight(1f)) {
                    AppSearchBar(vm.query, { vm.query = it }, placeholder = "ابحث عن دكتور، عيادة، أو تخصص", onSearch = { onOpen("البحث") })
                }
                OutlinedButton(onClick = { onOpen("الفلاتر") }) { Icon(Icons.Outlined.Tune, "تصفية") }
            }
            AppCard(Modifier.fillMaxWidth(), selected = booking != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    AppBadge("موعدك الحالي", tone = BadgeTone.Primary)
                    if (booking != null) Text("دورك #${booking.queueNumber}", style = MaterialTheme.typography.titleLarge)
                }
                if (booking != null && clinic != null) {
                    Text(clinic.doctor + " — " + clinic.specialty, style = MaterialTheme.typography.titleMedium)
                    val current = if (booking.queueNumber > 8) "8" else "لم يبدأ"
                    Text("الدور الحالي: $current • الانتظار المتوقع: ${booking.waitingMinutes} دقيقة")
                    AppButton("تتبع الدور المباشر", { onOpen("متابعة الدور") }, Modifier.fillMaxWidth())
                } else {
                    Text("لا يوجد حجز حالي")
                    AppButton("ابحث عن عيادة", { onOpen("البحث") }, Modifier.fillMaxWidth())
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                Text("التخصصات الطبية", style = MaterialTheme.typography.titleLarge)
                val specialties = listOf("أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")
                val labels = listOf("جلدية", "أسنان", "أطفال", "قلب", "باطنة", "عظام")
                val symbols = listOf(Icons.Outlined.Healing, Icons.Outlined.MedicalServices, Icons.Outlined.ChildCare, Icons.Outlined.FavoriteBorder, Icons.Outlined.MedicalServices, Icons.Outlined.AccessibilityNew)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    items(specialties.size) { index ->
                        AppCard(Modifier.width(88.dp), selected = vm.specialty == specialties[index], onClick = {
                            vm.specialty = specialties[index]; onOpen("البحث")
                        }) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(symbols[index], null, tint = MaterialTheme.colorScheme.primary)
                                Text(labels[index])
                            }
                        }
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth(), onClick = { onOpen("المساعد") }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(Icons.Outlined.SmartToy, null, modifier = Modifier.padding(Dimens.Medium))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("المساعد الذكي", style = MaterialTheme.typography.titleMedium)
                        Text("اسأل عن أقرب عيادة وأقصر وقت انتظار", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Outlined.ChevronLeft, null)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("عيادات قريبة منك", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { onOpen("عرض العيادات") }) { Text("عرض الكل") }
                }
                AppBadge("بيانات تجريبية")
                val nearby = vm.filteredClinics.sortedBy { it.distance }.take(3)
                if (nearby.isEmpty()) Text("لا توجد عيادات مطابقة")
                nearby.forEach { item -> PatientClinicCard(item) { onOpen(item.name) } }
            }
        }
    }
}

@Composable
private fun PatientClinicCard(clinic: ClinicSummary, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(52.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.LocalHospital, null) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.ExtraSmall)) {
                Text(clinic.doctor, style = MaterialTheme.typography.titleMedium)
                AppBadge(if (clinic.openNow) "متاح الآن" else "مغلق", tone = if (clinic.openNow) BadgeTone.Success else BadgeTone.Neutral)
                Text("${clinic.specialty} • ${clinic.area} (${clinic.distance} كم)", style = MaterialTheme.typography.bodySmall)
                Text("★ ${clinic.rating}  •  ${clinic.price} ج.م  •  انتظار ${clinic.waitingMinutes} د", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
