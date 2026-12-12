package com.chattingku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.google.firebase.auth.FirebaseAuth

data class User(val id: String, val name: String, val about: String = "")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF0288D1))) {
                App()
                UpdateDialog()
            }
        }
    }
}

@Composable
fun App() {
    val auth = remember { FirebaseAuth.getInstance() }
    var uid by remember { mutableStateOf(auth.currentUser?.uid) }
    var partner by remember { mutableStateOf<User?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener {
            uid = it.currentUser?.uid
            if (uid == null) partner = null
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val me = uid
    val other = partner
    when {
        me == null -> AuthScreen()
        other == null -> UsersScreen(me) { partner = it }
        else -> {
            BackHandler { partner = null }
            ChatScreen(me, other) { partner = null }
        }
    }
}
