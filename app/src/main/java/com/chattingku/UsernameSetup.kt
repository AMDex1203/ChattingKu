package com.chattingku

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay

private val NAME_RULE = Regex("^[a-z0-9_.]{3,20}$")

// Panel pertama setelah daftar dan masuk: wajib membuat username sebelum memakai aplikasi
@Composable
fun UsernameSetup(me: String, onDone: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var name by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    // null = belum dicek, true = tersedia, false = sudah dipakai
    var free by remember { mutableStateOf<Boolean?>(null) }
    val valid = NAME_RULE.matches(name)

    LaunchedEffect(name) {
        free = null
        error = ""
        if (!valid) return@LaunchedEffect
        delay(450)
        db.collection("usernames").document(name).get()
            .addOnSuccessListener { free = !it.exists() }
    }

    fun save() {
        if (!valid || saving) return
        saving = true
        error = ""
        db.batch()
            .set(db.collection("usernames").document(name), mapOf("uid" to me))
            .set(db.collection("users").document(me), mapOf("username" to name), SetOptions.merge())
            .commitL("Daftar/buat-username", 2, 0)
            .addOnSuccessListener { onDone() }
            .addOnFailureListener {
                saving = false
                free = false
                error = "Username sudah dipakai atau gagal disimpan"
            }
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFE8F2FF), Color(0xFFF1ECFF))))
            .statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Image(painterResource(R.drawable.logo), null, Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
        Text("Buat username Anda", Modifier.padding(top = 20.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            "Username dipakai teman untuk menemukan Anda di ChattingKu. Pilih yang mudah diingat.",
            Modifier.padding(top = 8.dp), color = Color(0xFF6B7280), fontSize = 14.sp, textAlign = TextAlign.Center
        )
        Row(
            Modifier.padding(top = 28.dp).fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp))
                .background(Color.White).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("@", color = Color(0xFF0072FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f).padding(start = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (name.isEmpty()) Text("username", color = Color(0xFF9CA3AF), fontSize = 18.sp)
                BasicTextField(
                    name, { name = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' }.take(20) },
                    Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontSize = 18.sp, color = Color(0xFF1F2937)),
                    cursorBrush = SolidColor(Color(0xFF0072FF)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() })
                )
            }
        }
        // petunjuk dan status ketersediaan
        val (note, tone) = when {
            error.isNotEmpty() -> error to Color(0xFFDC2626)
            name.isEmpty() -> "3–20 karakter: huruf kecil, angka, _ atau ." to Color(0xFF6B7280)
            !valid -> "Minimal 3 karakter" to Color(0xFF6B7280)
            free == true -> "@$name tersedia" to Color(0xFF16A34A)
            free == false -> "@$name sudah dipakai" to Color(0xFFDC2626)
            else -> "Memeriksa…" to Color(0xFF6B7280)
        }
        Text(note, Modifier.padding(top = 8.dp).fillMaxWidth().padding(start = 20.dp), color = tone, fontSize = 13.sp)
        Box(
            Modifier.padding(top = 24.dp).fillMaxWidth().height(54.dp).clip(CircleShape)
                .background(
                    if (valid && free == true && !saving)
                        Brush.horizontalGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
                    else SolidColor(Color(0xFFC7D2E0))
                ).clickable(enabled = valid && free == true && !saving, onClick = ::save),
            contentAlignment = Alignment.Center
        ) {
            if (saving) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
            else Text("Lanjutkan", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        TextButton({ FirebaseAuth.getInstance().signOut() }) { Text("Keluar", color = Color(0xFF6B7280)) }
    }
}
