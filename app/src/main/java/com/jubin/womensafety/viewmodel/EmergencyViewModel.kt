package com.jubin.womensafety.viewmodel

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModel
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.jubin.womensafety.MainActivity
import com.jubin.womensafety.model.EmergencyContact
import com.jubin.womensafety.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

class EmergencyViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val db = Firebase.firestore
    
    private val _contacts = MutableStateFlow<List<EmergencyContact>>(emptyList())
    val contacts: StateFlow<List<EmergencyContact>> = _contacts

    private val _isEmergencyActive = MutableStateFlow(false)
    val isEmergencyActive: StateFlow<Boolean> = _isEmergencyActive

    private var emergencyListener: ListenerRegistration? = null
    private var riskZoneListener: ListenerRegistration? = null
    private var adminRiskListener: ListenerRegistration? = null
    private var ownEmergencyListener: ListenerRegistration? = null

    init {
        fetchContacts()
        fetchEmergencyStatus()
    }

    private fun fetchContacts() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val user = snapshot.toObject(User::class.java)
                    _contacts.value = user?.emergencyContacts ?: emptyList()
                }
            }
    }

    private fun fetchEmergencyStatus() {
        val uid = auth.currentUser?.uid ?: return
        ownEmergencyListener?.remove()
        ownEmergencyListener = db.collection("active_emergencies").document(uid)
            .addSnapshotListener { snapshot, _ ->
                _isEmergencyActive.value = snapshot != null && snapshot.exists()
            }
    }

    fun startNearbyEmergencyListener(context: Context) {
        val currentUid = auth.currentUser?.uid ?: return
        
        emergencyListener?.remove()
        emergencyListener = db.collection("active_emergencies")
            .addSnapshotListener { snapshots, e ->
                if (e != null || snapshots == null) return@addSnapshotListener
                
                snapshots.documentChanges.forEach { dc ->
                    if (dc.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                        val uid = dc.document.getString("uid")
                        if (uid != currentUid) {
                            val lat = dc.document.getDouble("lat") ?: 0.0
                            val lng = dc.document.getDouble("lng") ?: 0.0
                            checkAndNotify(context, lat, lng, uid ?: "Someone")
                        }
                    }
                }
            }
            
        startRiskZoneListener(context)
        startAdminRiskZoneListener(context)
    }

    private fun startAdminRiskZoneListener(context: Context) {
        adminRiskListener?.remove()
        adminRiskListener = db.collection("risk_zones")
            .addSnapshotListener { snapshots, e ->
                if (e != null || snapshots == null) return@addSnapshotListener
                val zones = snapshots.documents.mapNotNull { it.data }
                checkUserInAdminRiskZone(context, zones)
            }
    }

    private fun startRiskZoneListener(context: Context) {
        riskZoneListener?.remove()
        riskZoneListener = db.collection("emergency_history")
            .addSnapshotListener { snapshots, e ->
                if (e != null || snapshots == null) return@addSnapshotListener
                
                val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)
                val recentEmergencies = snapshots.documents.mapNotNull { it.data }
                    .filter { (it["timestamp"] as? Long ?: 0) > thirtyDaysAgo }

                if (recentEmergencies.isNotEmpty()) {
                    checkUserInHeatmapRiskZone(context, recentEmergencies)
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun checkUserInAdminRiskZone(context: Context, zones: List<Map<String, Any>>) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { myLocation ->
            if (myLocation != null) {
                for (zone in zones) {
                    val lat = zone["lat"] as? Double ?: continue
                    val lng = zone["lng"] as? Double ?: continue
                    val radius = (zone["radius"] as? Number)?.toDouble() ?: 500.0
                    val reason = zone["reason"] as? String ?: "High Risk Area"

                    val results = FloatArray(1)
                    Location.distanceBetween(myLocation.latitude, myLocation.longitude, lat, lng, results)
                    if (results[0] < radius) {
                        sendRiskNotification(context, "⚠️ Admin Security Alert", "You've entered a known risk area: $reason. Please stay alert.")
                        break
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkUserInHeatmapRiskZone(context: Context, history: List<Map<String, Any>>) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener { myLocation ->
            if (myLocation != null) {
                for (record in history) {
                    val lat = record["lat"] as? Double ?: continue
                    val lng = record["lng"] as? Double ?: continue
                    
                    val myDistResults = FloatArray(1)
                    Location.distanceBetween(myLocation.latitude, myLocation.longitude, lat, lng, myDistResults)
                    
                    if (myDistResults[0] < 200) {
                        val distinctUsersNearby = history.filter { other ->
                            val oLat = other["lat"] as? Double ?: return@filter false
                            val oLng = other["lng"] as? Double ?: return@filter false
                            val distResults = FloatArray(1)
                            Location.distanceBetween(lat, lng, oLat, oLng, distResults)
                            distResults[0] < 200
                        }.map { it["uid"] as? String }.distinct()

                        if (distinctUsersNearby.size >= 3) {
                            sendRiskNotification(context, "⚠️ High Risk Zone", "This area has seen multiple emergency reports recently. Stay alert.")
                            break
                        }
                    }
                }
            }
        }
    }

    private fun sendRiskNotification(context: Context, title: String, message: String) {
        val channelId = "risk_zone_alerts"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Risk Alerts", NotificationManager.IMPORTANCE_HIGH)
            notificationManager.createNotificationChannel(channel)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        notificationManager.notify(2002, builder.build())
    }

    @SuppressLint("MissingPermission")
    private fun checkAndNotify(context: Context, targetLat: Double, targetLng: Double, uid: String) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { myLocation ->
            if (myLocation != null) {
                val results = FloatArray(1)
                Location.distanceBetween(myLocation.latitude, myLocation.longitude, targetLat, targetLng, results)
                val distanceInMeters = results[0]

                if (distanceInMeters < 5000) { // 5km radius
                    sendLocalNotification(context, "NEARBY EMERGENCY!", "Someone within 5km needs help. Tap to see location.", targetLat, targetLng)
                }
            }
        }
    }

    private fun sendLocalNotification(context: Context, title: String, message: String, lat: Double, lng: Double) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("lat", lat)
            putExtra("lng", lng)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 
            System.currentTimeMillis().toInt(), 
            intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = "nearby_emergency"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Nearby Emergency", NotificationManager.IMPORTANCE_HIGH)
            notificationManager.createNotificationChannel(channel)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        notificationManager.notify(System.currentTimeMillis().toInt(), builder.build())
    }

    fun addContact(name: String, phone: String) {
        val uid = auth.currentUser?.uid ?: return
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        val timestamp = sdf.format(Date())

        val newContact = hashMapOf(
            "name" to name,
            "phone" to phone,
            "addedAt" to timestamp,
            "isPrimary" to false,
            "relationship" to "",
            "email" to "",
            "id" to UUID.randomUUID().toString()
        )

        db.collection("users").document(uid).update(
            "emergencyContacts", FieldValue.arrayUnion(newContact),
            "updatedAt", timestamp
        )
    }

    fun deleteContact(contact: EmergencyContact) {
        val uid = auth.currentUser?.uid ?: return
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        val timestamp = sdf.format(Date())

        db.collection("users").document(uid).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) {
                val contacts = snapshot.get("emergencyContacts") as? List<Map<String, Any>>
                if (contacts != null) {
                    val contactToRemove = contacts.find { it["phone"] == contact.phone && it["name"] == contact.name }
                    if (contactToRemove != null) {
                        db.collection("users").document(uid).update(
                            "emergencyContacts", FieldValue.arrayRemove(contactToRemove),
                            "updatedAt", timestamp
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun triggerEmergency(context: Context) {
        if (_isEmergencyActive.value) return
        
        val uid = auth.currentUser?.uid ?: return
        val timestampStr = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { 
            timeZone = TimeZone.getTimeZone("UTC") 
        }.format(Date())

        db.collection("users").document(uid).update(
            "emergencyTriggerCount", FieldValue.increment(1),
            "updatedAt", timestampStr
        )

        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val mapsUrl = "https://www.google.com/maps?q=${location.latitude},${location.longitude}"
                val alert = hashMapOf(
                    "uid" to uid,
                    "lat" to location.latitude,
                    "lng" to location.longitude,
                    "timestamp" to System.currentTimeMillis()
                )
                
                db.collection("active_emergencies").document(uid).set(alert)
                db.collection("emergency_history").add(alert)
                
                db.collection("users").document(uid).get().addOnSuccessListener { snapshot ->
                    @Suppress("UNCHECKED_CAST")
                    val contactsList = snapshot.get("emergencyContacts") as? List<Map<String, Any>>
                    if (contactsList != null) {
                        val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
                        contactsList.forEach { contact ->
                            val phone = contact["phone"] as? String
                            if (!phone.isNullOrEmpty()) {
                                smsManager.sendTextMessage(phone, null, "SHE App EMERGENCY! Help me at: $mapsUrl", null, null)
                            }
                        }
                    }
                }
                Toast.makeText(context, "SOS Sent!", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun deactivateEmergency() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("active_emergencies").document(uid).delete()
    }

    @SuppressLint("MissingPermission")
    fun shareLocation(context: Context) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val msg = "My updated location: https://www.google.com/maps?q=${location.latitude},${location.longitude}"
                val uid = auth.currentUser?.uid ?: return@addOnSuccessListener
                db.collection("users").document(uid).get().addOnSuccessListener { snapshot ->
                    @Suppress("UNCHECKED_CAST")
                    val contactsList = snapshot.get("emergencyContacts") as? List<Map<String, Any>>
                    if (contactsList != null) {
                        val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
                        contactsList.forEach { contact ->
                            val phone = contact["phone"] as? String
                            if (!phone.isNullOrEmpty()) smsManager.sendTextMessage(phone, null, msg, null, null)
                        }
                    }
                }
                Toast.makeText(context, "Location shared", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        emergencyListener?.remove()
        riskZoneListener?.remove()
        adminRiskListener?.remove()
        ownEmergencyListener?.remove()
    }
}
