package com.chattingku

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsersScreen(me: String, onOpen: (User) -> Unit) {
    var users by remember { mutableStateOf(listOf<User>()) }
    var error by remember { mutableStateOf("") }

    DisposableEffect(me) {
        val reg = FirebaseFirestore.getInstance().collection("users")
            .addSnapshotListener { snap, e ->
                error = e?.localizedMessage ?: ""
                if (snap != null) users = snap.documents
                    .filter { it.id != me }
                    .map { User(it.id, it.getString("name") ?: "Tanpa nama") }
                    .sortedBy { it.name.lowercase() }
            }
        onDispose { reg.remove() }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("ChattingKu") }, actions = {
            TextButton({ FirebaseAuth.getInstance().signOut() }) { Text("Keluar") }
        })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (error.isNotEmpty()) item { Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
            else if (users.isEmpty()) item { Text("Belum ada pengguna lain", Modifier.padding(16.dp)) }
            items(users, key = { it.id }) { user ->
                ListItem(headlineContent = { Text(user.name) }, modifier = Modifier.clickable { onOpen(user) })
                HorizontalDivider()
            }
        }
    }
}
