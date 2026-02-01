package com.jubin.womensafety.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.jubin.womensafety.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class AuthViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val db = Firebase.firestore

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser

    private val _userData = MutableStateFlow<User?>(null)
    val userData: StateFlow<User?> = _userData

    private var userListener: ListenerRegistration? = null

    init {
        auth.addAuthStateListener {
            val user = it.currentUser
            _currentUser.value = user
            if (user != null) {
                startListeningToUserData(user.uid)
            } else {
                stopListeningToUserData()
            }
        }
    }

    private fun startListeningToUserData(uid: String) {
        userListener?.remove()
        userListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("AuthViewModel", "Error fetching user data: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    try {
                        val user = snapshot.toObject(User::class.java)
                        _userData.value = user
                        Log.d("AuthViewModel", "User data updated: ${user?.name}")
                    } catch (e: Exception) {
                        Log.e("AuthViewModel", "Mapping error: ${e.message}")
                    }
                } else {
                    Log.d("AuthViewModel", "Snapshot is null or doesn't exist")
                }
            }
    }

    private fun stopListeningToUserData() {
        userListener?.remove()
        userListener = null
        _userData.value = null
    }

    override fun onCleared() {
        super.onCleared()
        stopListeningToUserData()
    }

    fun login(email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        auth.signInWithEmailAndPassword(email, pass)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError(it.message ?: "Login failed") }
    }

    fun signup(name: String, email: String, phone: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        auth.createUserWithEmailAndPassword(email, pass)
            .addOnSuccessListener { result ->
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val timestamp = sdf.format(Date())
                
                val user = User(
                    uid = result.user!!.uid,
                    name = name,
                    email = email,
                    phone = phone,
                    createdAt = timestamp,
                    updatedAt = timestamp
                )
                db.collection("users").document(result.user!!.uid).set(user)
                    .addOnSuccessListener { onSuccess() }
            }
            .addOnFailureListener { onError(it.message ?: "Signup failed") }
    }

    fun logout() {
        auth.signOut()
    }
}
