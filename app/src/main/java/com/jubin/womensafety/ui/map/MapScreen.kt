package com.jubin.womensafety.ui.map

import android.annotation.SuppressLint
import android.location.Location
import android.util.Log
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
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.maps.android.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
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
    val client = remember { OkHttpClient() }
    val gson = remember { Gson() }
    
    var nearbyPlaces by remember { mutableStateOf<List<SafePlace>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(20.5937, 78.9629), 4f)
    }

    LaunchedEffect(Unit) {
        try {
            val location = fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
            location?.let {
                val userLatLng = LatLng(it.latitude, it.longitude)
                cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(userLatLng, 15f))
                
                isSearching = true
                nearbyPlaces = fetchOSMNearbyPlaces(client, gson, it.latitude, it.longitude)
                isSearching = false
            }
        } catch (e: Exception) {
            Log.e("MapScreen", "Error: ${e.message}")
            isSearching = false
        }
    }

    val helplines = listOf(
        Helpline("Women Helpline", "1091"),
        Helpline("Police", "100"),
        Helpline("Domestic Abuse", "181"),
        Helpline("Ambulance", "102"),
        Helpline("Child Helpline", "1098")
    )

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                        icon = BitmapDescriptorFactory.defaultMarker(
                            when(place.type) {
                                "Police" -> BitmapDescriptorFactory.HUE_AZURE
                                "Hospital" -> BitmapDescriptorFactory.HUE_RED
                                "Worship" -> BitmapDescriptorFactory.HUE_VIOLET
                                "Hostel" -> BitmapDescriptorFactory.HUE_ORANGE
                                else -> BitmapDescriptorFactory.HUE_YELLOW
                            }
                        )
                    )
                }
            }
            
            if (isSearching) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                var selectedTab by remember { mutableIntStateOf(0) }
                TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                        Text("OSM Safe Places", modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                    }
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                        Text("Helplines", modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (selectedTab == 0) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (nearbyPlaces.isEmpty() && !isSearching) {
                            item { Text("No OSM safe places found nearby.", color = Color.Gray, modifier = Modifier.padding(16.dp)) }
                        }
                        items(nearbyPlaces) { place ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.LocationOn, null, modifier = Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.primary)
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
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Phone, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(helpline.name, fontWeight = FontWeight.Bold)
                                    Text(helpline.number, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold)
                                }
                                Button(onClick = { /* Call */ }, shape = RoundedCornerShape(12.dp)) { Text("Call") }
                            }
                            Divider(color = Color.LightGray.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

suspend fun fetchOSMNearbyPlaces(
    client: OkHttpClient,
    gson: Gson,
    lat: Double,
    lng: Double
): List<SafePlace> = withContext(Dispatchers.IO) {
    val places = mutableListOf<SafePlace>()
    try {
        // Overpass API Query for OSM
        val query = """
            [out:json][timeout:25];
            (
              node["amenity"="police"](around:5000,$lat,$lng);
              node["amenity"="hospital"](around:5000,$lat,$lng);
              node["amenity"="place_of_worship"](around:5000,$lat,$lng);
              node["tourism"="hostel"](around:5000,$lat,$lng);
            );
            out body;
        """.trimIndent()

        val url = "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder().url(url).build()
        
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val jsonResponse = gson.fromJson(body, JsonObject::class.java)
                val elements = jsonResponse.getAsJsonArray("elements")
                
                elements.forEach { element ->
                    val obj = element.asJsonObject
                    val tags = obj.getAsJsonObject("tags")
                    val name = tags.get("name")?.asString ?: "Unnamed Safe Place"
                    val pLat = obj.get("lat").asDouble
                    val pLng = obj.get("lon").asDouble
                    
                    val type = when {
                        tags.has("amenity") && tags.get("amenity").asString == "police" -> "Police"
                        tags.has("amenity") && tags.get("amenity").asString == "hospital" -> "Hospital"
                        tags.has("amenity") && tags.get("amenity").asString == "place_of_worship" -> "Worship"
                        tags.has("tourism") && tags.get("tourism").asString == "hostel" -> "Hostel"
                        else -> "Safe Zone"
                    }

                    val resultsDist = FloatArray(1)
                    Location.distanceBetween(lat, lng, pLat, pLng, resultsDist)
                    val distKm = (resultsDist[0] / 100).roundToInt() / 10.0
                    
                    places.add(SafePlace(name, type, LatLng(pLat, pLng), "$distKm km"))
                }
            }
        }
    } catch (e: Exception) {
        Log.e("MapScreen", "OSM Error: ${e.message}")
    }
    return@withContext places.distinctBy { it.name }.sortedBy { it.distance }
}
