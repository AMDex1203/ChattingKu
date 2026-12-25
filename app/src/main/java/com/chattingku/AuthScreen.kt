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
    var reset by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf("") }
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

    // jeda antar pengiriman email reset, disimpan agar tidak hilang saat aplikasi ditutup
    val cooldown = remember { appContext.getSharedPreferences("reset_password", android.content.Context.MODE_PRIVATE) }
    var until by remember { mutableStateOf(cooldown.getLong("until", 0L)) }
    var wait by remember { mutableStateOf(0L) } // sisa detik
    LaunchedEffect(until) {
        do {
            wait = ((until - System.currentTimeMillis() + 999) / 1000).coerceIn(0L, 60L)
            kotlinx.coroutines.delay(1000)
        } while (wait > 0)
    }

    fun sendReset() {
        if (loading || until > System.currentTimeMillis()) return
        val target = email.trim()
        sent = ""
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(target).matches()) {
            error = "Masukkan alamat email yang benar"
            return
        }
        loading = true
        error = ""
        val auth = FirebaseAuth.getInstance()
        auth.setLanguageCode("id") // email reset berbahasa Indonesia
        auth.sendPasswordResetEmail(target)
            .addOnSuccessListener {
                loading = false
                until = System.currentTimeMillis() + 60_000
                wait = 60
                cooldown.edit().putLong("until", until).apply()
                sent = "Jika $target terdaftar, link reset sudah dikirim. Periksa kotak masuk dan folder Spam."
            }
            .addOnFailureListener { loading = false; error = it.localizedMessage ?: "Gagal mengirim email" }
    }
    fun backToLogin() { reset = false; error = ""; sent = "" }
    androidx.activity.compose.BackHandler(reset) { backToLogin() }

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
                    modifier = Modifier.size(84.dp).offset(y = (sin(phase * 2) * 5).dp))
                Spacer(Modifier.height(8.dp))
                Text("ChattingKu", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text("Ngobrol lebih dekat, kapan saja", fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
                Spacer(Modifier.height(28.dp))
                val corner = RoundedCornerShape(10.dp)
                val muted = Color(0xFF6B7280)
                val ink = Color(0xFF111827)
                val full = Modifier.fillMaxWidth()
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color(0xFFF5F7FB),
                    unfocusedBorderColor = Color(0xFFE2E8F0), focusedBorderColor = Color(0xFF0072FF),
                    focusedTextColor = ink, unfocusedTextColor = ink
                )
                Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = Color.White,
                    shadowElevation = 16.dp) {
                    Column(Modifier.animateContentSize()) {
                        // garis aksen gradasi di tepi atas
                        Box(full.height(4.dp).background(Brush.horizontalGradient(blue)))
                        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column {
                                Text(if (reset) "Reset password" else if (register) "Buat akun" else "Masuk",
                                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = ink)
                                Text(
                                    if (reset) "Kami akan mengirim link untuk membuat password baru ke email Anda."
                                    else if (register) "Lengkapi data berikut untuk mulai mengobrol."
                                    else "Selamat datang kembali!",
                                    fontSize = 13.sp, color = muted
                                )
                            }
                            AnimatedVisibility(register && !reset) {
                                OutlinedTextField(name, { name = it }, full, label = { Text("Nama") },
                                    singleLine = true, shape = corner, colors = fieldColors,
                                    leadingIcon = { Icon(Fa.Person, null, Modifier.size(18.dp), muted) })
                            }
                            OutlinedTextField(email, { email = it }, full, label = { Text("Email") },
                                singleLine = true, shape = corner, colors = fieldColors,
                                enabled = !(reset && (loading || wait > 0)),
                                leadingIcon = { Icon(Fa.Email, null, Modifier.size(18.dp), muted) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                            if (!reset) OutlinedTextField(password, { password = it }, full,
                                label = { Text("Password") }, singleLine = true, shape = corner, colors = fieldColors,
                                leadingIcon = { Icon(Fa.Lock, null, Modifier.size(18.dp), muted) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = if (showPassword) VisualTransformation.None
                                    else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton({ showPassword = !showPassword }) {
                                        Icon(if (showPassword) Fa.EyeOff else Fa.Eye,
                                            if (showPassword) "Sembunyikan password" else "Lihat password",
                                            Modifier.size(20.dp), muted)
                                    }
                                })
                            if (!register && !reset) Text(
                                "Lupa password?",
                                Modifier.align(Alignment.End).clickable { reset = true; error = "" }
                                    .padding(vertical = 2.dp),
                                color = Color(0xFF0072FF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                            val shown = error.ifEmpty { if (reset) "" else AccessGate.notice }
                            if (shown.isNotEmpty()) Text(shown, color = Color(0xFFB91C1C), fontSize = 13.sp)
                            if (reset && sent.isNotEmpty()) Text(
                                sent, full.clip(corner).background(Color(0xFFE7F6EC)).padding(12.dp),
                                color = Color(0xFF166534), fontSize = 13.sp
                            )
                            Box(
                                full.height(50.dp).clip(corner)
                                    .background(Brush.horizontalGradient(
                                        if (reset && wait > 0) listOf(Color(0xFF9CA3AF), Color(0xFF9CA3AF)) else blue))
                                    .clickable(enabled = !loading && !(reset && wait > 0)) { if (reset) sendReset() else submit() },
                                contentAlignment = Alignment.Center
                            ) {
                                if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White)
                                else Text(
                                    if (reset) (if (wait > 0) "Kirim ulang dalam $wait dtk"
                                        else if (sent.isEmpty()) "Kirim link reset" else "Kirim ulang")
                                    else if (register) "Daftar" else "Masuk",
                                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp
                                )
                            }
                            TextButton({
                                if (reset) backToLogin() else { register = !register; error = "" }
                            }, full) {
                                Text(if (reset) "Kembali ke halaman masuk"
                                    else if (register) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar")
                            }
                        }
                    }
                }
            }
        }
    }
}
