package com.chattingku

import androidx.compose.ui.res.painterResource
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AuthScreen() {
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext

    fun submit() {
        AccessGate.notice = ""
        // mode debug: akun baru pasti belum bercentang biru, jadi pendaftaran ditutup
        if (register && AccessGate.required) {
            error = AccessGate.DENIED
            return
        }
        if (email.isBlank() || password.length < 6 || (register && name.isBlank())) {
            error = "Lengkapi data (password minimal 6 karakter)"
            return
        }
        loading = true
        error = ""
        val auth = FirebaseAuth.getInstance()
        val fail = { e: Exception -> loading = false; error = e.localizedMessage ?: "Gagal" }
        if (register) {
            val displayName = name.trim()
            auth.createUserWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener { result ->
                    FirebaseFirestore.getInstance().collection("users")
                        .document(result.user!!.uid)
                        .setL(mapOf("name" to displayName), "Auth/buat-profil")
                }
                .addOnFailureListener(fail)
        } else {
            // dibersihkan sebelum masuk agar centang biru dibaca ulang dari server, bukan dari hasil lama
            VerifiedCache.clear(appContext)
            auth.signInWithEmailAndPassword(email.trim(), password).addOnFailureListener(fail)
        }
    }

    var showPassword by remember { mutableStateOf(false) }
    val anim = rememberInfiniteTransition(label = "bg")
    val shift by anim.animateFloat(0f, 1500f,
        infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "shift")
    val phase by anim.animateFloat(0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "phase")
    val entrance = remember { MutableTransitionState(false).apply { targetState = true } }
    val blue = listOf(Color(0xFF00C6FF), Color(0xFF0072FF), Color(0xFF6A5BFF))

    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(blue + Color(0xFF00E5D0), Offset(shift, 0f),
                Offset(shift + 900f, 1800f), TileMode.Mirror)
        ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            fun bubble(x: Float, y: Float, r: Float, offset: Float) = drawCircle(
                Color.White.copy(alpha = 0.14f), r.dp.toPx(),
                Offset(size.width * x, size.height * y + sin(phase + offset) * 24.dp.toPx())
            )
            bubble(0.1f, 0.12f, 70f, 0f)
            bubble(0.92f, 0.22f, 45f, 2f)
            bubble(0.85f, 0.88f, 90f, 4f)
            bubble(0.12f, 0.8f, 35f, 1f)
        }
        AnimatedVisibility(
            visibleState = entrance,
            enter = fadeIn(tween(800)) + slideInVertically(tween(800)) { it / 3 }
        ) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(painterResource(R.drawable.logo), contentDescription = null,
                    modifier = Modifier.size(96.dp).offset(y = (sin(phase * 2) * 6).dp))
                Spacer(Modifier.height(8.dp))
                Text("ChattingKu", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text(if (register) "Buat akun barumu" else "Selamat datang kembali!",
                    color = Color.White.copy(alpha = 0.9f))
                Spacer(Modifier.height(24.dp))
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.96f)),
                    elevation = CardDefaults.cardElevation(12.dp)
                ) {
                    Column(Modifier.padding(20.dp).animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val full = Modifier.fillMaxWidth()
                        val round = RoundedCornerShape(16.dp)
                        AnimatedVisibility(register) {
                            OutlinedTextField(name, { name = it }, full, label = { Text("Nama") },
                                singleLine = true, shape = round)
                        }
                        OutlinedTextField(email, { email = it }, full, label = { Text("Email") },
                            singleLine = true, shape = round,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(password, { password = it }, full, label = { Text("Password") },
                            singleLine = true, shape = round,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = if (showPassword) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton({ showPassword = !showPassword }) {
                                    Text(if (showPassword) "Tutup" else "Lihat")
                                }
                            })
                        val shown = error.ifEmpty { AccessGate.notice }
                        if (shown.isNotEmpty()) Text(shown, color = MaterialTheme.colorScheme.error)
                        Box(
                            full.height(52.dp).clip(round)
                                .background(Brush.horizontalGradient(blue))
                                .clickable(enabled = !loading, onClick = ::submit),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loading) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White)
                            else Text(if (register) "DAFTAR" else "MASUK",
                                color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        TextButton({ register = !register; error = "" }, full) {
                            Text(if (register) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar")
                        }
                    }
                }
            }
        }
    }
}
