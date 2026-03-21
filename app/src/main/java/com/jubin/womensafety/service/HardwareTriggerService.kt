package com.jubin.womensafety.service

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.jubin.womensafety.MainActivity
import com.jubin.womensafety.utils.CameraHelper
import android.telephony.SmsManager
import java.text.SimpleDateFormat
import java.util.*

class HardwareTriggerService : LifecycleService() {

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private lateinit var cameraHelper: CameraHelper
    private var emergencyStatusListener: ListenerRegistration? = null
    private var isCurrentlyEmergency = false

    private val TAG = "HardwareTrigger"
    private val DEVICE_NAME = "SHE_SAFE_BUTTON"
    private val SERVICE_UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
    private val CHARACTERISTIC_UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")

    override fun onCreate() {
        super.onCreate()
        cameraHelper = CameraHelper(this)
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter
        startForegroundService()

        if (bluetoothAdapter?.isEnabled == true) {
            startScanning()
        }
        
        observeEmergencyStatus()
    }

    private fun startForegroundService() {
        val channelId = "hardware_protection"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Hardware Protection", NotificationManager.IMPORTANCE_LOW)
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
        startForeground(101, createNotification("SHE App Protection Active", "Listening for hardware SOS button..."))
    }

    private fun createNotification(title: String, text: String, isEmergency: Boolean = false): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        
        return NotificationCompat.Builder(this, "hardware_protection")
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(if (isEmergency) android.R.drawable.ic_notification_overlay else android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .setPriority(if (isEmergency) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setColor(if (isEmergency) 0xFFFF0000.toInt() else 0xFFE91E63.toInt())
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun observeEmergencyStatus() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        emergencyStatusListener?.remove()
        emergencyStatusListener = Firebase.firestore.collection("active_emergencies").document(uid)
            .addSnapshotListener { snapshot, _ ->
                val isActive = snapshot != null && snapshot.exists()
                if (isActive) {
                    if (!isCurrentlyEmergency) {
                        isCurrentlyEmergency = true
                        Log.d(TAG, "Emergency status: ACTIVE. Starting capture...")
                        updateNotification(true)
                        cameraHelper.startEmergencyCapture(this)
                    }
                } else {
                    if (isCurrentlyEmergency) {
                        isCurrentlyEmergency = false
                        Log.d(TAG, "Emergency status: INACTIVE. Stopping recording...")
                        updateNotification(false)
                        cameraHelper.stopRecording()
                    }
                }
            }
    }

    private fun updateNotification(isEmergency: Boolean) {
        val notification = if (isEmergency) {
            createNotification("EMERGENCY ACTIVATED", "Evidence is being recorded. Help is on the way.", true)
        } else {
            createNotification("SHE App Protection Active", "Listening for hardware SOS button...")
        }
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(101, notification)
    }

    @SuppressLint("MissingPermission")
    private fun startScanning() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCallback)
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val name = result?.device?.name ?: result?.scanRecord?.deviceName
            if (name == DEVICE_NAME) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(this)
                connectToDevice(result!!.device)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                gatt.close()
                startScanning()
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val service = gatt.getService(SERVICE_UUID)
            val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
            if (characteristic != null) {
                gatt.setCharacteristicNotification(characteristic, true)
                val descriptor = characteristic.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                if (descriptor != null) {
                    val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(descriptor, value)
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.value = value
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(descriptor)
                    }
                }
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            val value = characteristic.getStringValue(0) ?: ""
            if (value == "SOS_TRIGGERED") triggerDbEmergency()
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (String(value, Charsets.UTF_8) == "SOS_TRIGGERED") triggerDbEmergency()
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerDbEmergency() {
        val auth = FirebaseAuth.getInstance()
        val db = Firebase.firestore
        val uid = auth.currentUser?.uid ?: return

        // Open app UI
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(launchIntent)

        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            val mapsUrl = "https://www.google.com/maps?q=${location?.latitude ?: 0.0},${location?.longitude ?: 0.0}"
            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

            db.collection("users").document(uid).update("emergencyTriggerCount", FieldValue.increment(1), "updatedAt", timestamp)
            val alert = hashMapOf("uid" to uid, "lat" to (location?.latitude ?: 0.0), "lng" to (location?.longitude ?: 0.0), "timestamp" to System.currentTimeMillis())
            db.collection("active_emergencies").document(uid).set(alert)
            db.collection("emergency_history").add(alert)

            db.collection("users").document(uid).get().addOnSuccessListener { snapshot ->
                @Suppress("UNCHECKED_CAST")
                val contactsList = snapshot.get("emergencyContacts") as? List<Map<String, Any>>
                if (contactsList != null) {
                    val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(SmsManager::class.java) else SmsManager.getDefault()
                    contactsList.forEach { contact ->
                        val phone = contact["phone"] as? String
                        if (!phone.isNullOrEmpty()) smsManager.sendTextMessage(phone, null, "SHE App EMERGENCY! Help me at: $mapsUrl", null, null)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        emergencyStatusListener?.remove()
        bluetoothGatt?.close()
    }
}
