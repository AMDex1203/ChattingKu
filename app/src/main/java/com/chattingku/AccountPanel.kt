package com.chattingku

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import kotlinx.coroutines.launch

// Kurva gerak sama dengan panel Daftar Teman
private val enterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val exitEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
private val brandBrush = Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
private val mutedColor = Color(0xFF6B7280)

// Panel Akun: masuk dari kanan seperti Daftar Teman, layar di belakangnya ikut bergeser.
@Composable
fun AccountPanel(open: Boolean, onClose: () -> Unit, maskedEmail: String, onLogout: () -> Unit) {
    if (!open) return
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // layar utama membaca posisi panel dari animasi ini (sama seperti panel Daftar Teman)
    DisposableEffect(progress) {
        FriendPanel.source = progress
        onDispose { FriendPanel.source = null }
    }

    fun close() {
        scope.launch {
            progress.animateTo(0f, tween(300, easing = exitEasing))
            onClose()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialog()
        LaunchedEffect(Unit) {
            withFrameNanos { }
            progress.animateTo(1f, tween(350, easing = enterEasing))
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = (1f - progress.value) * size.width }) {
            AccountPage(top, bottom, maskedEmail, onBack = { close() }, onLogout = onLogout)
        }
    }
}

@Composable
private fun AccountPage(
    top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp,
    maskedEmail: String, onBack: () -> Unit, onLogout: () -> Unit
) {
    DebugPanel("AKUN", "panel Akun di Profil")
    BackHandler { onBack() }
    var changePassword by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFE8F2FF), Color(0xFFF1ECFF))))
    ) {
        Row(
            Modifier.fillMaxWidth().background(brandBrush).height(64.dp + top).padding(top = top).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali", tint = Color.White) }
            Text("Akun", Modifier.padding(start = 6.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        // Baris dibagi rata mengisi tinggi layar sampai ke bawah, seperti halaman Akun WhatsApp.
        // Di layar yang sangat pendek tinggi baris tidak kurang dari 68dp dan daftar bisa digulir.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fixed = 8.dp + 17.dp * 2 + 40.dp + 16.dp // jarak atas, dua pemisah, judul bagian, jarak bawah
            val rowHeight = ((maxHeight - bottom - fixed) / 7).coerceIn(68.dp, 104.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom + 16.dp)) {
                Spacer(Modifier.height(8.dp))
                // fitur di bawah ini menyusul: tampil redup dan tidak bisa diketuk
                AccountRow(AddPersonIcon, "Tambah akun", height = rowHeight, enabled = false)
                SectionDivider()
                SectionLabel("Login dan keamanan")
                AccountRow(KeyIcon, "Passkey", height = rowHeight, enabled = false)
                AccountRow(Icons.Filled.Lock, "Password", "Ubah password", height = rowHeight) { changePassword = true }
                AccountRow(Icons.Filled.Email, "Alamat email", maskedEmail, height = rowHeight, enabled = false)
                AccountRow(LockCheckIcon, "Verifikasi dua langkah", height = rowHeight, enabled = false)
                AccountRow(ShieldAlertIcon, "Notifikasi keamanan", height = rowHeight, enabled = false)
                SectionDivider()
                AccountRow(Icons.AutoMirrored.Filled.ExitToApp, "Keluar", "Keluar dari akun ini",
                    height = rowHeight, danger = true, onClick = onLogout)
            }
        }
    }

    if (changePassword) ChangePasswordDialog { changePassword = false }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp), color = mutedColor, fontSize = 14.sp)
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color(0xFF0072FF).copy(alpha = 0.12f))
}

@Composable
private fun AccountRow(
    icon: ImageVector, title: String, subtitle: String? = null, height: androidx.compose.ui.unit.Dp = 68.dp,
    enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit = {}
) {
    val tint = if (danger) Color(0xFFE53935) else mutedColor
    Row(
        Modifier.fillMaxWidth().height(height).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint.copy(alpha = if (enabled) 1f else 0.5f))
        Column(Modifier.padding(start = 28.dp).weight(1f)) {
            Text(
                title, fontSize = 17.sp,
                color = if (danger) tint else Color(0xFF1F2937).copy(alpha = if (enabled) 1f else 0.5f)
            )
            if (subtitle != null) Text(subtitle, color = mutedColor, fontSize = 14.sp)
        }
        if (!enabled) Text("Segera", color = Color(0xFF9CA3AF), fontSize = 12.sp)
    }
}

// Ubah password: masuk ulang dengan password lama lalu pasang yang baru
@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
        error = when {
            next.length < 6 -> "Password baru minimal 6 karakter"
            next != confirm -> "Konfirmasi password tidak sama"
            next == current -> "Password baru harus berbeda dari yang lama"
            else -> ""
        }
        if (error.isNotEmpty()) return
        val user = FirebaseAuth.getInstance().currentUser
        val email = user?.email
        if (user == null || email == null) { error = "Akun tidak ditemukan"; return }
        loading = true
        user.reauthenticate(EmailAuthProvider.getCredential(email, current))
            .addOnSuccessListener {
                user.updatePassword(next)
                    .addOnSuccessListener {
                        Toast.makeText(context, "Password berhasil diubah", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                    .addOnFailureListener {
                        loading = false
                        error = if (it is FirebaseAuthWeakPasswordException) "Password baru terlalu lemah"
                        else it.localizedMessage ?: "Gagal mengubah password"
                    }
            }
            .addOnFailureListener {
                loading = false
                error = if (it is FirebaseAuthInvalidCredentialsException) "Password saat ini salah"
                else it.localizedMessage ?: "Gagal memeriksa password"
            }
    }

    var show by remember { mutableStateOf(false) }
    val canSubmit = !loading && current.isNotEmpty() && next.isNotEmpty() && confirm.isNotEmpty()
    val transform = if (show) VisualTransformation.None else PasswordVisualTransformation()
    val fieldShape = RoundedCornerShape(16.dp)
    val eye: @Composable () -> Unit = {
        IconButton({ show = !show }) {
            Icon(if (show) EyeOffIcon else EyeIcon, if (show) "Sembunyikan password" else "Tampilkan password",
                Modifier.size(22.dp), tint = mutedColor)
        }
    }

    Dialog(
        onDismissRequest = { if (!loading) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !loading, dismissOnClickOutside = !loading,
            usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(brandBrush),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Lock, null, Modifier.size(30.dp), tint = Color.White) }
                Text("Ubah password", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1F2937))
                Text(
                    "Masukkan password saat ini, lalu pilih password baru.",
                    color = mutedColor, fontSize = 14.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    current, { current = it }, Modifier.fillMaxWidth(), label = { Text("Password saat ini") },
                    leadingIcon = { Icon(Icons.Filled.Lock, null, tint = mutedColor) }, trailingIcon = eye,
                    singleLine = true, shape = fieldShape, visualTransformation = transform,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
                )
                OutlinedTextField(
                    next, { next = it }, Modifier.fillMaxWidth(), label = { Text("Password baru") },
                    leadingIcon = { Icon(Icons.Filled.Lock, null, tint = mutedColor) }, trailingIcon = eye,
                    singleLine = true, shape = fieldShape, visualTransformation = transform,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
                )
                OutlinedTextField(
                    confirm, { confirm = it }, Modifier.fillMaxWidth(), label = { Text("Ulangi password baru") },
                    leadingIcon = { Icon(Icons.Filled.Lock, null, tint = mutedColor) }, trailingIcon = eye,
                    singleLine = true, shape = fieldShape, visualTransformation = transform,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSubmit) submit() })
                )
                Text("Minimal 6 karakter.", Modifier.fillMaxWidth(), color = mutedColor, fontSize = 12.sp)
                if (error.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFFEE2E2)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(18.dp), tint = Color(0xFFB91C1C))
                    Text(error, Modifier.padding(start = 8.dp), color = Color(0xFFB91C1C), fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onDismiss, Modifier.weight(1f).height(48.dp), enabled = !loading) {
                        Text("Batal", color = mutedColor)
                    }
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (canSubmit || loading) brandBrush else Brush.horizontalGradient(listOf(Color(0xFFD1D5DB), Color(0xFFD1D5DB))))
                            .then(if (canSubmit) Modifier.clickable(onClick = ::submit) else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = Color.White)
                        else Text("Simpan", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
