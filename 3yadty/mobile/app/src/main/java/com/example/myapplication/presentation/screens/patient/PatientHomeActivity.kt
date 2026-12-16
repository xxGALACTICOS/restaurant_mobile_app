package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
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
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.patient.PatientHomeViewModel
import com.example.myapplication.ui.theme.*

class PatientHomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val vm: PatientHomeViewModel = viewModel()
                PatientHomeScreen(vm = vm, onOpen = { title ->
                    if (title == "حجوزاتي" || title == "متابعة الدور") startActivity(Intent(this, MyAppointmentsActivity::class.java)) else if (title == "البحث" || title == "عرض العيادات") startActivity(Intent(this, ClinicSearchActivity::class.java).putExtra("query", vm.query).putExtra("specialty", vm.specialty)) else { val clinic = com.example.myapplication.data.repository.MockClinics.items.find { it.name == title }; if (clinic != null) startActivity(Intent(this, ClinicDetailsActivity::class.java).putExtra("clinic_id", clinic.id)) else Toast.makeText(this, "سيتم تنفيذ: " + title, Toast.LENGTH_SHORT).show() }
                })
            }
        }
    }
}

@Composable
fun PatientHomeScreen(onOpen: (String) -> Unit, vm: PatientHomeViewModel = viewModel()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                listOf("الرئيسية", "البحث", "حجوزاتي", "حسابي").forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = index == 0,
                        onClick = { if (index != 0) onOpen(label) },
                        icon = { Text(listOf("⌂", "⌕", "▤", "○")[index], style = MaterialTheme.typography.titleLarge) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("أهلاً بك، أحمد", style = MaterialTheme.typography.headlineMedium)
                    Text("احجز دورك بسهولة")
                }
                TextButton(onClick = { onOpen("الإشعارات") }) { Text("الإشعارات") }
            }
            AppBadge("بيانات تجريبية", tone = BadgeTone.Neutral)
            AppSearchBar(vm.query, { vm.query = it }, onSearch = { onOpen("البحث") })
            AppCard(Modifier.fillMaxWidth()) {
                Text("حجزك الحالي", style = MaterialTheme.typography.titleLarge)
                val booking = com.example.myapplication.data.repository.MockBookings.items.lastOrNull { it.status == "Upcoming" }; val clinic = com.example.myapplication.data.repository.MockClinics.items.find { it.id == booking?.clinicId }; Text(clinic?.doctor ?: "لا يوجد حجز حالي")
                if (booking != null) AppBadge("انتظار ${booking.waitingMinutes} دقيقة", tone = BadgeTone.Warning)
                AppButton("حجوزاتي", { onOpen("حجوزاتي") }, Modifier.fillMaxWidth())
            }
            Text("التخصصات الطبية", style = MaterialTheme.typography.titleLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                items(vm.specialties) { specialty ->
                    FilterChip(selected = vm.specialty == specialty, onClick = { vm.specialty = specialty }, label = { Text(specialty) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("عيادات بالقرب منك", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { onOpen("عرض العيادات") }) { Text("عرض الكل") }
            }
            if (vm.filteredClinics.isEmpty()) Text("لا توجد عيادات مطابقة")
            vm.filteredClinics.forEach { clinic ->
                PatientClinicCard(clinic) { onOpen(clinic.name) }
            }
            AppButton("اسأل المساعد الذكي", { onOpen("المساعد الذكي") }, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

@Composable
private fun PatientClinicCard(clinic: ClinicSummary, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Text(clinic.name, style = MaterialTheme.typography.titleLarge)
        Text(clinic.doctor + " • " + clinic.specialty)
        Text(clinic.area, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${clinic.price} ج.م", style = MaterialTheme.typography.titleMedium)
            AppBadge("انتظار ${clinic.waitingMinutes} دقيقة", tone = BadgeTone.Primary)
        }
    }
}
