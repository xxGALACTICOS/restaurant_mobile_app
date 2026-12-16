package com.example.myapplication.presentation.screens.auth

import android.location.Geocoder
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.presentation.components.OpenClinicMap
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ClinicMapPickerDialog(initialLatitude: Double?, initialLongitude: Double?, onDismiss: () -> Unit, onLocationSelected: (Double, Double, String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var point by remember { mutableStateOf(LatLng(initialLatitude ?: 30.0444, initialLongitude ?: 31.2357)) }
    var ready by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حدد موقع العيادة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("اضغط على الخريطة لتحديد موقع العيادة.")
                OpenClinicMap(Modifier.fillMaxWidth().height(320.dp)) { map ->
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(point, 15.0))
                    map.addMarker(MarkerOptions().position(point).title("موقع العيادة"))
                    map.addOnMapClickListener { location ->
                        point = location
                        map.clear()
                        map.addMarker(MarkerOptions().position(location).title("موقع العيادة"))
                        true
                    }
                    ready = true
                }
                Text("%.6f, %.6f".format(Locale.US, point.latitude, point.longitude))
                if (!ready) Text("يتم تحميل الخريطة...")
            }
        },
        confirmButton = {
            TextButton(enabled = ready && !saving, onClick = {
                saving = true
                val selected = point
                scope.launch {
                    val address = withContext(Dispatchers.IO) {
                        try {
                            @Suppress("DEPRECATION")
                            Geocoder(context, Locale("ar", "EG")).getFromLocation(selected.latitude, selected.longitude, 1)?.firstOrNull()?.getAddressLine(0).orEmpty()
                        } catch (_: Exception) { "" }
                    }
                    onLocationSelected(selected.latitude, selected.longitude, address)
                    saving = false
                }
            }) { Text("تأكيد الموقع") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
