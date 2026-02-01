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
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ViewModel
import com.google.android.gms.location.LocationServices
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

    init {
        fetchContacts()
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
        val newContact = EmergencyContact(name, phone)
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { 
            timeZone = TimeZone.getTimeZone("UTC") 
        }.format(Date())

        db.collection("users").document(uid).update(
            "emergencyContacts", FieldValue.arrayUnion(newContact),
            "updatedAt", timestamp
        )
    }

    fun deleteContact(contact: EmergencyContact) {
        val uid = auth.currentUser?.uid ?: return
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { 
            timeZone = TimeZone.getTimeZone("UTC") 
        }.format(Date())

        db.collection("users").document(uid).update(
            "emergencyContacts", FieldValue.arrayRemove(contact),
            "updatedAt", timestamp
        )
    }

    @SuppressLint("MissingPermission")
    fun triggerEmergency(context: Context) {
        if (_isEmergencyActive.value) return
        _isEmergencyActive.value = true
        
        val uid = auth.currentUser?.uid ?: return
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { 
            timeZone = TimeZone.getTimeZone("UTC") 
        }.format(Date())

        db.collection("users").document(uid).update(
            "emergencyTriggerCount", FieldValue.increment(1),
            "updatedAt", timestamp
        )

        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val locationMsg = "EMERGENCY! I need help. My location: https://www.google.com/maps?q=${location.latitude},${location.longitude}"
                sendSmsToContacts(context, locationMsg)
                
                val alert = hashMapOf(
                    "uid" to uid,
                    "lat" to location.latitude,
                    "lng" to location.longitude,
                    "timestamp" to System.currentTimeMillis()
                )
                db.collection("active_emergencies").document(uid).set(alert)
                Toast.makeText(context, "SOS Sent!", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun sendSmsToContacts(context: Context, message: String) {
        val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

        _contacts.value.forEach { contact ->
            try {
                smsManager.sendTextMessage(contact.phone, null, message, null, null)
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    fun deactivateEmergency() {
        _isEmergencyActive.value = false
        val uid = auth.currentUser?.uid ?: return
        db.collection("active_emergencies").document(uid).delete()
    }

    @SuppressLint("MissingPermission")
    fun shareLocation(context: Context) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val msg = "My updated location: https://www.google.com/maps?q=${location.latitude},${location.longitude}"
                sendSmsToContacts(context, msg)
                Toast.makeText(context, "Location shared", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        emergencyListener?.remove()
    }
}
