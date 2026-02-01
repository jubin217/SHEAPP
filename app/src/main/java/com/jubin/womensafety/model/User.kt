package com.jubin.womensafety.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

@IgnoreExtraProperties
data class User(
    @DocumentId
    @PropertyName("uid")
    var uid: String = "",

    @PropertyName("name")
    var name: String = "",

    @PropertyName("email")
    var email: String = "",

    @PropertyName("phone")
    var phone: String = "",

    @PropertyName("emergencyTriggerCount")
    var emergencyTriggerCount: Int = 0,

    @PropertyName("emergencyContacts")
    var emergencyContacts: List<EmergencyContact> = emptyList(),

    @PropertyName("createdAt")
    var createdAt: String = "",

    @PropertyName("updatedAt")
    var updatedAt: String = ""
)

@IgnoreExtraProperties
data class EmergencyContact(
    @PropertyName("name")
    var name: String = "",
    
    @PropertyName("phone")
    var phone: String = "",
    
    @PropertyName("id")
    var id: String = "",
    
    @PropertyName("relationship")
    var relationship: String = "",
    
    @PropertyName("email")
    var email: String = "",
    
    @PropertyName("isPrimary")
    var isPrimary: Boolean = false,
    
    @PropertyName("addedAt")
    var addedAt: String = ""
)

data class ChatMessage(
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)
