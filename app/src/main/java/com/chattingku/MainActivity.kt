package com.chattingku

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.google.firebase.auth.FirebaseAuth

data class User(val id: String, val name: String, val about: String = "",
    val photo: String = "", val lastSeen: Long = 0, val lastOnline: Long = 0)

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        NotifyService.appVisible = true
        DebugLog.aksi("Aplikasi tampil di layar")
        HomeRefresh.now()
    }

    override fun onStop() {
        NotifyService.appVisible = false
        DebugLog.aksi("Aplikasi ke latar")
        DebugLog.summary("aplikasi ke latar")
        ChatBackup.backup(this)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DebugLog.init(this)
        enableEdgeToEdge()
        createMessageChannel(this)
        val app = applicationContext
        com.google.firebase.auth.FirebaseAuth.getInstance().addAuthStateListener { ChatBackup.restore(app) }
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

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    uid?.let {
        Presence(it)
        MessageNotifier(it)
    }

    val me = uid
    val other = partner
    // null = sedang diperiksa, true = belum punya username
    var needsUsername by remember(me) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(me) {
        if (me == null) return@LaunchedEffect
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(me).get()
            .addOnSuccessListener { needsUsername = it.getString("username").isNullOrEmpty() }
            .addOnFailureListener { needsUsername = false } // gagal memeriksa: jangan mengunci pengguna
    }
    when {
        me == null -> AuthScreen()
        needsUsername == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        needsUsername == true -> UsernameSetup(me) { needsUsername = false }
        other == null -> UsersScreen(me) { partner = it }
        else -> {
            BackHandler { partner = null }
            ChatScreen(me, other) { partner = null }
        }
    }
}
