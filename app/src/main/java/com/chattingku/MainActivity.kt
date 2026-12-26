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
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth

data class User(val id: String, val name: String, val about: String = "",
    val photo: String = "", val lastSeen: Long = 0, val lastOnline: Long = 0, val username: String = "")

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        NotifyService.appVisible = true
        NotifyService.openChatWith?.let { NotifyService.clear(this, it) }
        DebugLog.banner("APP FOREGROUND (tampil di layar)")
        HomeRefresh.now()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        NotifyService.openFrom(intent)
    }

    override fun onStop() {
        NotifyService.appVisible = false
        DebugLog.banner("APP BACKGROUND (ke latar)")
        DebugLog.summary("aplikasi ke latar")
        ChatBackup.backup(this)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DebugLog.init(this)
        enableEdgeToEdge()
        createMessageChannel(this)
        if (savedInstanceState == null) NotifyService.openFrom(intent)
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
    val me = uid
    val other = partner

    // Mode debug: hanya akun bercentang biru yang boleh masuk. Build biasa langsung lolos.
    var access by remember(me) { mutableStateOf<Boolean?>(if (AccessGate.required) null else true) }
    var accessTry by remember(me) { mutableStateOf(0) }
    var accessFailed by remember(me) { mutableStateOf(false) }
    LaunchedEffect(me, accessTry) {
        if (me == null || !AccessGate.required) return@LaunchedEffect
        accessFailed = false
        AccessGate.check(me) { ok ->
            when (ok) {
                true -> { AccessGate.notice = ""; access = true }
                false -> AccessGate.deny()
                null -> accessFailed = true
            }
        }
    }

    uid?.let {
        if (access == true) {
            Presence(it)
            MessageNotifier(it)
        }
    }
    // null = sedang diperiksa, true = belum punya username
    var needsUsername by remember(me) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(me, access) {
        if (me == null || access != true) return@LaunchedEffect
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(me).get()
            .addOnSuccessListener { needsUsername = it.getString("username").isNullOrEmpty() }
            .addOnFailureListener { needsUsername = false } // gagal memeriksa: jangan mengunci pengguna
    }
    // ketukan notifikasi: langsung buka chat pengirimnya setelah aplikasi siap
    val context = androidx.compose.ui.platform.LocalContext.current
    val pending = NotifyService.pending
    LaunchedEffect(pending, me, access, needsUsername) {
        val (from, to) = pending ?: return@LaunchedEffect
        if (me == null || access != true || needsUsername != false) return@LaunchedEffect
        if (to != me) { NotifyService.pending = null; return@LaunchedEffect }
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(from).get()
            .addOnSuccessListener { partner = it.toUser(); NotifyService.pending = null }
            .addOnFailureListener { NotifyService.pending = null }
    }
    // chat dibuka lewat jalan apa pun: notifikasinya dihapus
    LaunchedEffect(other?.id) { other?.let { NotifyService.clear(context, it.id) } }

    when {
        me == null -> AuthScreen()
        access != true -> AccessCheckScreen(
            failed = accessFailed,
            onRetry = { accessTry++ },
            onExit = { AccessGate.deny("") }
        )
        needsUsername == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        needsUsername == true -> UsernameSetup(me) { needsUsername = false }
        other == null -> UsersScreen(me) { partner = it }
        else -> {
            BackHandler { partner = null }
            key(other.id) { ChatScreen(me, other) { partner = null } }
        }
    }
}
