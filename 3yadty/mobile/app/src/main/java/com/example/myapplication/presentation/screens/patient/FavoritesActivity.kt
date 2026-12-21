package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.*
import com.example.myapplication.presentation.components.*
import com.example.myapplication.ui.theme.*

class FavoritesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                FavoritesScreen({ finish() }, { startActivity(Intent(this, ClinicSearchActivity::class.java)) },
                    { startActivity(Intent(this, ClinicDetailsActivity::class.java).putExtra("clinic_id", it)) })
            }
        }
    }
}

@Composable
fun FavoritesScreen(onBack: () -> Unit, onSearch: () -> Unit, onDetails: (Int) -> Unit, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val clinics = dataVm.clinicItems.filter { dataVm.isFavorite(it.id) }
    Scaffold(topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("العيادات المفضلة", onBack = onBack) } }) { padding ->
        if (clinics.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(Dimens.Large), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (dataVm.loading) {
                    CircularProgressIndicator()
                } else if (dataVm.error != null) {
                    Text(dataVm.error!!, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(Dimens.Medium))
                    AppButton("إعادة المحاولة", { dataVm.refresh() })
                } else {
                    Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(Dimens.Medium))
                    Text("لا توجد عيادات مفضلة", style = MaterialTheme.typography.titleLarge)
                    Text("احفظ العيادات التي تتابعها للوصول السريع إليها ومتابعة دورها.")
                    Spacer(Modifier.height(Dimens.Medium))
                    AppButton("استكشاف العيادات", onSearch)
                }
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(padding).padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small)) {
            items(clinics, key = { it.id }) { clinic ->
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Small)) {
                        Icon(Icons.Outlined.LocalHospital, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(clinic.doctor, style = MaterialTheme.typography.titleMedium)
                            Text("${clinic.specialty} • ${clinic.area}", style = MaterialTheme.typography.bodySmall)
                            Text("★ ${clinic.rating}    ${clinic.price} ج.م")
                        }
                        IconButton(onClick = { dataVm.removeFavorite(clinic.id) }, enabled = !dataVm.loading) {
                            Icon(Icons.Filled.Favorite, "إزالة من المفضلة", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.fillMaxWidth().padding(Dimens.Small), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المنتظرين: " + if (clinic.waitingPatients >= 0) clinic.waitingPatients.toString() else "غير متاح", style = MaterialTheme.typography.bodySmall)
                            Text("الانتظار المتوقع: " + if (clinic.waitingMinutes >= 0) clinic.waitingMinutes.toString() + " د" else "غير متاح", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    AppButton("عرض العيادة", { onDetails(clinic.id) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
