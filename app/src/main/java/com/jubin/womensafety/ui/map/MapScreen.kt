package com.jubin.womensafety.ui.map

import android.annotation.SuppressLint
import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

data class Helpline(val name: String, val number: String)

data class SafePlace(
    val name: String,
    val type: String,
    val latLng: LatLng,
    var distance: String = ""
)

@SuppressLint("MissingPermission")
@Composable
fun MapScreen() {
    val context = LocalContext.current
    val fusedLocationClient = remember { LocationServices.getFusedLocationProviderClient(context) }
    
    var userLocation by remember { mutableStateOf<LatLng?>(null) }
    var nearbyPlaces by remember { mutableStateOf<List<SafePlace>>(emptyList()) }
    
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(20.5937, 78.9629), 4f)
    }

    // Load user location and generate mock nearby places
    LaunchedEffect(Unit) {
        try {
            val location = fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
            location?.let {
                val userLatLng = LatLng(it.latitude, it.longitude)
                userLocation = userLatLng
                cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(userLatLng, 15f))
                
                // Generate Mock Safe Places nearby for demonstration
                nearbyPlaces = listOf(
                    SafePlace("Central Police Station", "Police Station", LatLng(it.latitude + 0.005, it.longitude + 0.005)),
                    SafePlace("St. Mary's Church", "Church", LatLng(it.latitude - 0.003, it.longitude + 0.002)),
                    SafePlace("City Women's Hostel", "Hostel", LatLng(it.latitude + 0.002, it.longitude - 0.004)),
                    SafePlace("Holy Spirit Church", "Church", LatLng(it.latitude + 0.006, it.longitude - 0.001)),
                    SafePlace("District Police HQ", "Police Station", LatLng(it.latitude - 0.005, it.longitude - 0.005)),
                    SafePlace("Peace Women's Hostel", "Hostel", LatLng(it.latitude - 0.002, it.longitude + 0.006))
                ).map { place ->
                    val results = FloatArray(1)
                    Location.distanceBetween(it.latitude, it.longitude, place.latLng.latitude, place.latLng.longitude, results)
                    val distKm = (results[0] / 100).roundToInt() / 10.0
                    place.copy(distance = "$distKm km")
                }.sortedBy { it.distance }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val helplines = listOf(
        Helpline("Women Helpline", "1091"),
        Helpline("Police", "100"),
        Helpline("Domestic Abuse", "181"),
        Helpline("Ambulance", "102")
    )

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Map Section
        Box(modifier = Modifier.weight(1.2f)) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(isMyLocationEnabled = true),
                uiSettings = MapUiSettings(myLocationButtonEnabled = true)
            ) {
                nearbyPlaces.forEach { place ->
                    Marker(
                        state = MarkerState(position = place.latLng),
                        title = place.name,
                        snippet = "${place.type} - ${place.distance} away",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
                    )
                }
            }
        }

        // Bottom Info Section
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                var selectedTab by remember { mutableIntStateOf(0) }
                TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                        Text("Nearby Safe Places", modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                    }
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                        Text("Helplines", modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (selectedTab == 0) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (nearbyPlaces.isEmpty()) {
                            item { Text("Finding safe places near you...", color = Color.Gray, modifier = Modifier.padding(16.dp)) }
                        }
                        items(nearbyPlaces) { place ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        modifier = Modifier.padding(12.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(place.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text("${place.type} • ${place.distance}", color = Color.Gray, fontSize = 14.sp)
                                }
                            }
                            Divider(color = Color.LightGray.copy(alpha = 0.5f))
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(helplines) { helpline ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(helpline.name, fontWeight = FontWeight.Bold)
                                    Text(helpline.number, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold)
                                }
                                Button(onClick = { /* Call logic */ }, shape = RoundedCornerShape(12.dp)) {
                                    Text("Call")
                                }
                            }
                            Divider(color = Color.LightGray.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}
