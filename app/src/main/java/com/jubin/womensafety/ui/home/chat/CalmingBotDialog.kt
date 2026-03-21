package com.jubin.womensafety.ui.home.chat

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jubin.womensafety.model.ChatMessage
import com.jubin.womensafety.viewmodel.AuthViewModel
import com.jubin.womensafety.viewmodel.EmergencyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalmingBotDialog(
    onDismiss: () -> Unit, 
    authViewModel: AuthViewModel = viewModel(),
    emergencyViewModel: EmergencyViewModel = viewModel()
) {
    val userData by authViewModel.userData.collectAsState()
    val isEmergencyActive by emergencyViewModel.isEmergencyActive.collectAsState()
    val scope = rememberCoroutineScope()
    
    val apiKey = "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"
    val modelId = "zai-org/GLM-5:novita"
    
    val client = remember { 
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build() 
    }
    val gson = remember { Gson() }

    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage("Hello ${userData?.name ?: "there"}! I'm your SHE App companion. ${if (isEmergencyActive) "I know SOS is active—stay with me, help is coming." else "How can I support you right now?"}", false)
            )
        )
    }
    var inputText by remember { mutableStateOf("") }
    var isTyping by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("AI Calming Companion") },
                    actions = {
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                )

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    reverseLayout = false
                ) {
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                    items(messages) { message ->
                        ChatBubble(message)
                    }
                    if (isTyping) {
                        item {
                            Text("Bot is thinking...", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Surface(tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .padding(8.dp)
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Talk to me...") },
                            shape = RoundedCornerShape(24.dp),
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    val userText = inputText
                                    messages = messages + ChatMessage(userText, true)
                                    inputText = ""
                                    isTyping = true
                                    
                                    scope.launch {
                                        val botResponse = fetchAIResponse(
                                            client, gson, apiKey, modelId, userText, 
                                            userData?.name, 
                                            isEmergencyActive, 
                                            userData?.emergencyContacts?.size ?: 0
                                        )
                                        messages = messages + ChatMessage(botResponse, false)
                                        isTyping = false
                                    }
                                }
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            enabled = !isTyping
                        ) {
                            Text("➤")
                        }
                    }
                }
            }
        }
    }
}

suspend fun fetchAIResponse(
    client: OkHttpClient, 
    gson: Gson, 
    apiKey: String, 
    modelId: String, 
    userMessage: String,
    userName: String?,
    isSosTriggered: Boolean,
    contactCount: Int
): String = withContext(Dispatchers.IO) {
    try {
        val systemPrompt = "You are a specialized calming assistant for the SHE App (a women's safety app). " +
                "User Name: ${userName ?: "User"}. " +
                "SOS Status: ${if (isSosTriggered) "ACTIVE (Emergency is in progress)" else "Inactive"}. " +
                "Trusted Contacts: $contactCount people are in their circle. " +
                "Your goal: Be extremely gentle and supportive. ${if (isSosTriggered) "Remind them that their $contactCount contacts have been notified and help is on the way." else "If they are in danger, remind them to use the SOS button."} " +
                "Provide short, comforting responses in 1-2 sentences."
        
        val messagesArray = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", systemPrompt)
            })
            add(JsonObject().apply {
                addProperty("role", "user")
                addProperty("content", userMessage)
            })
        }

        val jsonRequest = JsonObject().apply {
            addProperty("model", modelId)
            add("messages", messagesArray)
            addProperty("max_tokens", 150)
            addProperty("stream", false)
        }

        val requestBody = gson.toJson(jsonRequest).toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("https://router.huggingface.co/v1/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                Log.e("HF_BOT", "Error ${response.code}: $responseBody")
                return@withContext "I'm here for you. Please take a deep breath."
            }
            
            val jsonResponse = gson.fromJson(responseBody, JsonObject::class.java)
            val choices = jsonResponse.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                return@withContext choices.get(0).asJsonObject
                    .getAsJsonObject("message")
                    .get("content").asString.trim()
            }
            
            "I'm listening. I'm here to support you."
        }
    } catch (e: Exception) {
        Log.e("HF_BOT", "Exception: ${e.message}")
        "I'm here for you. Please stay safe."
    }
}

@Composable
fun ChatBubble(message: ChatMessage) {
    val alignment = if (message.isUser) Alignment.End else Alignment.Start
    val color = if (message.isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
    val textColor = if (message.isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = color,
            shape = RoundedCornerShape(
                topStart = 12.dp,
                topEnd = 12.dp,
                bottomStart = if (message.isUser) 12.dp else 0.dp,
                bottomEnd = if (message.isUser) 0.dp else 12.dp
            )
        ) {
            Text(
                text = message.text,
                modifier = Modifier.padding(12.dp),
                color = textColor
            )
        }
    }
}
