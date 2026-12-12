package com.chattingku

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

data class Message(val id: String, val senderId: String, val text: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(me: String, partner: User, onBack: () -> Unit) {
    val chatId = listOf(me, partner.id).sorted().joinToString("_")
    val ref = remember(chatId) {
        FirebaseFirestore.getInstance().collection("chats").document(chatId).collection("messages")
    }
    var messages by remember { mutableStateOf(listOf<Message>()) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    DisposableEffect(chatId) {
        val reg = ref.orderBy("time", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Gagal memuat"
                if (snap != null) messages = snap.documents.map {
                    Message(it.id, it.getString("senderId") ?: "", it.getString("text") ?: "")
                }
            }
        onDispose { reg.remove() }
    }

    fun send() {
        val body = text.trim()
        if (body.isEmpty()) return
        ref.add(mapOf("senderId" to me, "text" to body, "time" to FieldValue.serverTimestamp()))
            .addOnFailureListener { error = it.localizedMessage ?: "Gagal mengirim" }
        text = ""
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(partner.name) }, navigationIcon = {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            })
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding().padding(8.dp)) {
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(1000) }, Modifier.weight(1f),
                        placeholder = { Text("Tulis pesan") }, maxLines = 4)
                    Spacer(Modifier.width(8.dp))
                    Button(::send) { Text("Kirim") }
                }
            }
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp), reverseLayout = true) {
            items(messages, key = { it.id }) { msg ->
                val mine = msg.senderId == me
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(
                        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.widthIn(max = 280.dp)
                    ) { Text(msg.text, Modifier.padding(12.dp)) }
                }
            }
        }
    }
}
