package com.example.myapplication.presentation.screens.auth

import android.location.Geocoder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ClinicMapPickerDialog(
    initialLatitude: Double?,
    initialLongitude: Double?,
    onDismiss: () -> Unit,
    onLocationSelected: (Double, Double, String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var selectedPoint by remember {
        mutableStateOf(
            if (initialLatitude != null && initialLongitude != null) {
                LatLng(initialLatitude, initialLongitude)
            } else {
                LatLng(30.0444, 31.2357)
            }
        )
    }
    var mapReady by remember { mutableStateOf(false) }
    var marker by remember { mutableStateOf<Marker?>(null) }
    val mapView = remember { MapView(context) }

    DisposableEffect(mapView, lifecycleOwner) {
        mapView.onCreate(null)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حدد موقع العيادة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "اضغط على المكان المطلوب أو حرّك الدبوس لتحديد موقع العيادة.",
                    style = MaterialTheme.typography.bodyMedium
                )
                AndroidView(
                    factory = {
                        mapView.apply {
                            getMapAsync(OnMapReadyCallback { googleMap ->
                                mapReady = true
                                googleMap.uiSettings.isZoomControlsEnabled = true
                                googleMap.uiSettings.isMapToolbarEnabled = false
                                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(selectedPoint, 15f))
                                marker = googleMap.addMarker(
                                    MarkerOptions()
                                        .position(selectedPoint)
                                        .title("موقع العيادة")
                                        .draggable(true)
                                )
                                googleMap.setOnMapClickListener { point ->
                                    selectedPoint = point
                                    marker?.position = point
                                }
                                googleMap.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
                                    override fun onMarkerDragStart(value: Marker) = Unit
                                    override fun onMarkerDrag(value: Marker) = Unit
                                    override fun onMarkerDragEnd(value: Marker) {
                                        selectedPoint = value.position
                                    }
                                })
                            })
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                )
                Text(
                    "خط العرض: %.6f   خط الطول: %.6f".format(
                        Locale.US,
                        selectedPoint.latitude,
                        selectedPoint.longitude
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                if (!mapReady) {
                    Text(
                        "يتم تحميل الخريطة...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val point = selectedPoint
                    scope.launch {
                        val address = withContext(Dispatchers.IO) {
                            try {
                                @Suppress("DEPRECATION")
                                Geocoder(context, Locale("ar", "EG"))
                                    .getFromLocation(point.latitude, point.longitude, 1)
                                    ?.firstOrNull()
                                    ?.getAddressLine(0)
                                    .orEmpty()
                            } catch (_: Exception) {
                                ""
                            }
                        }
                        onLocationSelected(point.latitude, point.longitude, address)
                    }
                }
            ) {
                Text("تأكيد الموقع")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
