package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import com.example.myapplication.data.repository.PatientRepositories
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.domain.models.*
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.viewmodels.patient.BookingViewModel
import com.example.myapplication.ui.theme.*

class BookAppointmentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val clinic = PatientRepositories.clinics.items.find { it.id == intent.getIntExtra("clinic_id", -1) }
        if (clinic == null) { finish(); return }
        setContent {
            MyApplicationTheme {
                BookAppointmentScreen(clinic, onBack = { finish() }, onConfirmed = {
                    startActivity(Intent(this, BookingConfirmationActivity::class.java).putExtra("reference", it.reference))
                    finish()
                })
            }
        }
    }
}

@Composable
fun BookAppointmentScreen(clinic: ClinicSummary, onBack: () -> Unit, onConfirmed: (PatientBooking) -> Unit, vm: BookingViewModel = viewModel()) {
    LaunchedEffect(vm.confirmed) { vm.confirmed?.let(onConfirmed) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("حجز موعد", onBack = onBack) } },
        bottomBar = {
            Surface {
                AppButton("تأكيد الحجز — ${clinic.price} ج.م", { vm.confirm(clinic) },
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(Dimens.Medium), enabled = !vm.loading)
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AppCard(Modifier.fillMaxWidth()) {
                Text(clinic.doctor, style = MaterialTheme.typography.titleLarge)
                Text("${clinic.specialty} • ${clinic.area}")
                Text("${clinic.price} ج.م")
            }
            Text("اختر اليوم", style = MaterialTheme.typography.titleLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                itemsIndexed(vm.dates) { index, date ->
                    FilterChip(vm.day == index, { vm.day = index }, label = { Text(date) })
                }
            }
            Text("الفترة المتاحة", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                vm.periods.forEachIndexed { index, period ->
                    AppCard(Modifier.weight(1f), selected = vm.period == index, onClick = { vm.period = index }) {
                        Text(period, style = MaterialTheme.typography.titleMedium)
                        Text(if (index == 0) "02:00 م – 06:00 م" else "06:30 م – 10:00 م")
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                val expectedQueue = vm.expectedQueue(clinic)
                val expectedWait = vm.expectedWait(clinic)
                Text("دورك المتوقع: " + if (expectedQueue > 0) expectedQueue.toString() else "سيتم تحديده بعد تأكيد الحجز")
                Text("الانتظار: " + if (expectedWait >= 0) expectedWait.toString() + " دقيقة" else "غير متاح قبل تأكيد الحجز")
                Text("الكشف: ${clinic.price} ج.م")
                AppBadge("قد يتغير وقت الكشف حسب حركة الدور", tone = BadgeTone.Warning)
            }
            AppCard(Modifier.fillMaxWidth()) {
                AppTextField(vm.name, { vm.name = it }, "اسم المريض", error = vm.error)
                OutlinedTextField(vm.notes, { vm.notes = it }, Modifier.fillMaxWidth(),
                    label = { Text("ملاحظات للزيارة (اختياري)") }, minLines = 2, maxLines = 4)
            }
        }
    }
}
