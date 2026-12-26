package com.example.myapplication.presentation.screens.patient

import com.example.myapplication.core.HoursDisplay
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh(clinic) }
    LaunchedEffect(vm.confirmed) { vm.confirmed?.let(onConfirmed) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("حجز موعد", onBack = onBack) } },
        bottomBar = {
            Surface {
                AppButton("تأكيد الحجز — ${clinic.price} ج.م", { vm.confirm(clinic) },
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(Dimens.Medium), enabled = !vm.loading && vm.selected != null)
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
            TextButton(onClick = { vm.refresh(clinic) }, enabled = !vm.loading) {
                Text("تحديث المواعيد")
            }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (vm.loaded && vm.dates.isEmpty()) {
                Text("لا توجد فترات متاحة لك خلال الأسبوع القادم بدءًا من اليوم. راجع حجوزاتك أو جرّب عيادة أخرى.")
            }
            if (vm.selected != null) {
                Text("اختر موعدًا خلال ٧ أيام من اليوم", style = MaterialTheme.typography.titleLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    itemsIndexed(vm.dates) { _, date ->
                        FilterChip(vm.selected?.date == date, { vm.chooseDate(date) },
                            label = { Text(vm.dateLabel(date)) }, enabled = !vm.loading)
                    }
                }
                Text("الفترات المتاحة بتوقيت القاهرة", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                    vm.periods.forEach { slot ->
                        AppCard(Modifier.fillMaxWidth(), selected = vm.selected == slot, onClick = { vm.select(slot) }) {
                            Text(HoursDisplay.window(slot.window), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                vm.selected?.let { slot ->
                    Text("رقم الدور المتوقع لليوم: ${slot.number}")
                    Text("مدة انتظار تقديرية حسب الدور الحالي: ${slot.waitMinutes} دقيقة")
                }
                Text("الكشف: ${clinic.price} ج.م")
                AppBadge("قد يتغير وقت الكشف حسب حركة الدور", tone = BadgeTone.Warning)
            }
            AppCard(Modifier.fillMaxWidth()) {
                AppTextField(vm.name, { vm.name = it }, "اسم المريض", error = null)
                OutlinedTextField(vm.notes, { vm.notes = it }, Modifier.fillMaxWidth(),
                    label = { Text("ملاحظات للزيارة (اختياري)") }, minLines = 2, maxLines = 4)
            }
        }
    }
}
