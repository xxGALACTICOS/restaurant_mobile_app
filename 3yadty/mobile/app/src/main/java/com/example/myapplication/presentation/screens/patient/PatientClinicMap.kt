package com.example.myapplication.presentation.screens.patient

import android.Manifest
import android.content.pm.PackageManager
import android.location.LocationManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.presentation.components.*
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.annotations.MarkerOptions

@Composable
fun PatientClinicMap(clinics: List<ClinicSummary>, onDetails: (ClinicSummary) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var userPoint by remember { mutableStateOf<LatLng?>(null) }
    var locationMessage by remember { mutableStateOf("") }
    val selected = clinics.find { it.id == selectedId } ?: clinics.firstOrNull()
    fun hasLocation() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    fun locate() {
        if (!hasLocation()) return
        try {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val location = manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (location == null) locationMessage = "الموقع غير متاح حالياً، تأكد من تشغيل الموقع"
            else {
                val point = LatLng(location.latitude, location.longitude)
                userPoint = point
                map?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 14.0))
                locationMessage = "آخر موقع معروف للجهاز"
            }
        } catch (_: SecurityException) { locationMessage = "صلاحية الموقع غير متاحة" }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocation()) locate() else locationMessage = "لم يتم منح صلاحية الموقع"
    }
    LaunchedEffect(map, clinics, userPoint) {
        val ready = map ?: return@LaunchedEffect
        ready.clear()
        val ids = mutableMapOf<Long, Int>()
        clinics.forEach { clinic ->
            val lat = clinic.latitude
            val lng = clinic.longitude
            if (lat != null && lng != null) {
                val marker = ready.addMarker(MarkerOptions().position(LatLng(lat, lng)).title("${clinic.price} ج.م").snippet(clinic.doctor))
                ids[marker.id] = clinic.id
            }
        }
        userPoint?.let { ready.addMarker(MarkerOptions().position(it).title("موقعي")) }
        ready.setOnMarkerClickListener { marker ->
            ids[marker.id]?.let { selectedId = it }
            false
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            OpenClinicMap(Modifier.fillMaxSize()) { ready ->
                ready.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(30.025, 31.28), 11.0))
                map = ready
            }
            Button(
                onClick = {
                    if (hasLocation()) locate()
                    else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.dp)
            ) { Text("تحديد موقعي") }
        }
        if (locationMessage.isNotEmpty()) Text(locationMessage, style = MaterialTheme.typography.labelSmall)
        if (selected == null) Text("لا توجد عيادات مطابقة")
        else {
            AppCard(Modifier.fillMaxWidth(), selected = true) {
                Text(selected.doctor, style = MaterialTheme.typography.titleMedium)
                Text(selected.specialty + " • " + selected.price + " ج.م • انتظار " + if (selected.waitingMinutes >= 0) selected.waitingMinutes.toString() + " د" else "غير متاح", style = MaterialTheme.typography.bodySmall)
                AppButton("عرض التفاصيل", { onDetails(selected) }, Modifier.fillMaxWidth())
            }
        }
    }
}