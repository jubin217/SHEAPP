package com.jubin.womensafety.utils

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.text.SimpleDateFormat
import java.util.*

class CameraHelper(private val context: Context) {

    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private val TAG = "CameraHelper"

    @SuppressLint("MissingPermission")
    fun startEmergencyCapture(lifecycleOwner: LifecycleOwner) {
        Log.d(TAG, "Initializing Emergency Video Capture (No Photo)...")
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

        cameraProviderFuture.addListener({
            try {
                val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

                // 1. Setup Video Recorder
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HIGHEST))
                    .build()
                videoCapture = VideoCapture.withOutput(recorder)

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                // 2. Unbind everything first
                cameraProvider.unbindAll()
                
                // 3. Bind only Video use case
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    videoCapture
                )

                // 4. Start recording immediately
                startVideo()
                
            } catch (exc: Exception) {
                Log.e(TAG, "CameraX binding failed", exc)
            }

        }, ContextCompat.getMainExecutor(context))
    }

    private fun startVideo() {
        val videoCapture = this.videoCapture ?: return
        if (recording != null) {
            Log.d(TAG, "Recording already in progress.")
            return
        }

        val name = "SHE_VIDEO_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        
        // Use MediaStore for guaranteed gallery visibility
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SHE-App")
            }
        }

        val mediaStoreOutputOptions = MediaStoreOutputOptions
            .Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(contentValues)
            .build()

        Log.d(TAG, "Starting video recording: $name")
        
        recording = videoCapture.output
            .prepareRecording(context, mediaStoreOutputOptions)
            .apply { 
                if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    withAudioEnabled()
                }
            }
            .start(ContextCompat.getMainExecutor(context)) { recordEvent ->
                when(recordEvent) {
                    is VideoRecordEvent.Start -> {
                        Log.d(TAG, "Video recording started successfully")
                    }
                    is VideoRecordEvent.Finalize -> {
                        if (recordEvent.hasError()) {
                            Log.e(TAG, "Video recording finalized with error: ${recordEvent.error}")
                        } else {
                            val savedUri = recordEvent.outputResults.outputUri
                            Log.d(TAG, "Video saved successfully to MediaStore: $savedUri")
                        }
                        // Reset recording instance so it can be restarted if needed
                        recording = null
                    }
                }
            }
    }

    fun stopRecording() {
        Log.d(TAG, "Stopping video recording...")
        recording?.stop()
        recording = null
    }

    // Compatibility methods for service calls
    fun takePhoto(owner: LifecycleOwner) { 
        // Photo skipped as requested by user
        startEmergencyCapture(owner) 
    }
    
    fun startSilentRecording(owner: LifecycleOwner) { 
        startEmergencyCapture(owner) 
    }
}
