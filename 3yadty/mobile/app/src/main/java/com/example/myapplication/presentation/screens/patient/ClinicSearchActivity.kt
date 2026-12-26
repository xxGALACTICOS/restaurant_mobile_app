package com.example.myapplication.presentation.screens.patient

import android.os.Bundle
import com.example.myapplication.data.repository.PatientRepositories
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.navigation.AgentFlutterLauncher
import com.example.myapplication.presentation.viewmodels.patient.*
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.ui.theme.*

class ClinicSearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val vm: ClinicSearchViewModel = viewModel()
                LaunchedEffect(Unit) {
                    vm.query = intent.getStringExtra("query").orEmpty()
                    vm.filters = vm.filters.copy(specialty = intent.getStringExtra("specialty") ?: "الكل")
                }
                ClinicSearchScreen(vm, initialFilters = intent.getBooleanExtra("show_filters", false), onHome = { finish() }, onOpen = {
                    val clinic = PatientRepositories.clinics.items.find { clinic -> clinic.name == it }
                    when {
                        it == "حسابي" -> startActivity(Intent(this, PatientProfileActivity::class.java))
                        it == "حجوزاتي" -> startActivity(Intent(this, MyAppointmentsActivity::class.java))
                        it == "المساعد" -> AgentFlutterLauncher.launchPatientAssistant(this)
                        clinic != null -> startActivity(Intent(this, ClinicDetailsActivity::class.java).putExtra("clinic_id", clinic.id))
                        else -> Toast.makeText(this, "تعذر فتح الوجهة المطلوبة.", Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClinicSearchScreen(vm: ClinicSearchViewModel, onHome: () -> Unit, onOpen: (String) -> Unit, initialFilters: Boolean = false) {
    RefreshBookingsOnReturn()
    var showFilters by remember { mutableStateOf(initialFilters) }
    var mapMode by remember { mutableStateOf(false) }
    val results = vm.results()
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("الرئيسية", "العيادات", "حجوزاتي", "المساعد", "حسابي").forEachIndexed { i, label ->
                NavigationBarItem(selected = i == 1, onClick = {
                    if (i == 0) onHome() else if (i != 1) onOpen(label)
                }, icon = { Icon(patientNavIcons[i], null) }, label = { Text(label) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppSearchBar(vm.query, { vm.query = it }, Modifier.weight(1f), placeholder = "ابحث عن دكتور أو تخصص")
                TextButton(onClick = { showFilters = true }) { Text("فلترة") }
            }
            if (!mapMode) LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                items(vm.specialties) { specialty ->
                    FilterChip(vm.filters.specialty == specialty, { vm.filters = vm.filters.copy(specialty = specialty) }, label = { Text(specialty) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("تم العثور على ${results.size} عيادة")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { mapMode = false }) { Text("قائمة") }
                    TextButton(onClick = { mapMode = true }) { Text("خريطة") }
                }
            }
            
            if (mapMode) PatientClinicMap(results, { onOpen(it.name) }, Modifier.weight(1f))
            else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                if (results.isEmpty()) item { Text("لا توجد عيادات مطابقة") }
                items(results, key = { it.id }) { clinic ->
                    SearchClinicCard(clinic) { onOpen(clinic.name) }
                }
            }
        }
    }
    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            ClinicFiltersSheet(vm, onClose = { showFilters = false })
        }
    }
}

@Composable
private fun SearchClinicCard(clinic: ClinicSummary, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            com.example.myapplication.data.repository.rememberPhoto(clinic.imagePath)?.let {
                androidx.compose.foundation.Image(it, clinic.name, Modifier.size(48.dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Spacer(Modifier.width(8.dp))
            }
            Text(clinic.doctor, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            AppBadge(if (!clinic.openNow) "مغلق الآن" else if (clinic.waitingMinutes > 30) "مزدحم" else "متاح الآن",
                tone = if (!clinic.openNow) BadgeTone.Neutral else if (clinic.waitingMinutes > 30) BadgeTone.Warning else BadgeTone.Success)
        }
        Text(clinic.name)
        Text(clinic.specialty + " • " + clinic.area + " • " + if (clinic.distance.isNaN()) "المسافة غير متاحة" else clinic.distance.toString() + " كم", style = MaterialTheme.typography.bodySmall)
        Text("★ ${clinic.rating}     ${clinic.price} ج.م")
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
            Row(Modifier.fillMaxWidth().padding(Dimens.Small), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("المنتظرون: " + if (clinic.waitingPatients >= 0) clinic.waitingPatients.toString() else "غير متاح", style = MaterialTheme.typography.bodySmall)
                Text("الانتظار: " + if (clinic.waitingMinutes >= 0) clinic.waitingMinutes.toString() + " دقيقة" else "غير متاح", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ClinicFiltersSheet(vm: ClinicSearchViewModel, onClose: () -> Unit) {
    var draft by remember { mutableStateOf(vm.filters) }
    Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState()).padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("تصفية النتائج", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onClose) { Text("إغلاق") }
        }
        Text("التخصص الطبي")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            items(vm.specialties) { s -> FilterChip(draft.specialty == s, { draft = draft.copy(specialty = s) }, label = { Text(s) }) }
        }
        Text("سعر الكشف: حتى ${draft.maxPrice} ج.م")
        Slider(draft.maxPrice.toFloat(), { draft = draft.copy(maxPrice = it.toInt()) }, valueRange = 100f..800f)
        Text("أقصى مسافة")
        FilterOptions(listOf("3", "5", "10"), draft.maxDistance.toString()) { draft = draft.copy(maxDistance = it.toInt()) }
        Text("أقصى انتظار (دقيقة)")
        FilterOptions(listOf("15", "30", "60"), draft.maxWait.toString()) { draft = draft.copy(maxWait = it.toInt()) }
        Text("الحد الأدنى للتقييم")
        FilterOptions(listOf("0.0", "3.5", "4.0", "4.5", "4.8"), draft.minRating.toString()) { draft = draft.copy(minRating = it.toDouble()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.todayOnly, { draft = draft.copy(todayOnly = it) })
            Text("متاح للحجز اليوم")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.openOnly, { draft = draft.copy(openOnly = it) })
            Text("العيادة مفتوحة الآن")
        }
        Text("ترتيب حسب")
        FilterOptions(listOf("الأقرب مسافة", "الأقل سعراً", "الأعلى تقييماً", "الأقصر انتظاراً"), draft.sort) { draft = draft.copy(sort = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            AppButton("إعادة تعيين", { draft = ClinicFilters() }, Modifier.weight(1f), outlined = true)
            AppButton("تطبيق (${vm.results(draft).size})", { vm.filters = draft; onClose() }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FilterOptions(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
        items(options) { option -> FilterChip(option == selected, { onSelect(option) }, label = { Text(option) }) }
    }
}
