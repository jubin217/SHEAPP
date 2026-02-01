package com.jubin.womensafety.ui.home.chat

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
import com.jubin.womensafety.model.ChatMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalmingBotDialog(onDismiss: () -> Unit) {
    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage("Hello! I'm here to help you stay calm. How are you feeling right now?", false)
            )
        )
    }
    var inputText by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                TopAppBar(
                    title = { Text("Calming Bot") },
                    actions = {
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                )

                // Messages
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
                }

                // Input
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
                            placeholder = { Text("Type something...") },
                            shape = RoundedCornerShape(24.dp),
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    val userMsg = ChatMessage(inputText, true)
                                    messages = messages + userMsg
                                    val reply = getBotReply(inputText)
                                    messages = messages + ChatMessage(reply, false)
                                    inputText = ""
                                }
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text("➤")
                        }
                    }
                }
            }
        }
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

fun getBotReply(input: String): String {
    val text = input.lowercase()
    return when {
        text.contains("scared") || text.contains("afraid") || text.contains("panic") -> 
            "I'm here for you. Please focus on your breathing. Take a slow breath in... and out. You are not alone."
        text.contains("help") -> 
            "If you are in immediate danger, please press the SOS button. I am here to help you stay calm while help arrives."
        text.contains("hello") || text.contains("hi") -> 
            "Hi! I'm your calming companion. How can I help you feel safer right now?"
        text.contains("safe") -> 
            "I'm so glad to hear that. It's important to stay alert, but keep that sense of peace."
        else -> 
            "I hear you. Remember to keep your head up and stay aware of your surroundings. I'm right here in your pocket if you need to talk."
    }
}
