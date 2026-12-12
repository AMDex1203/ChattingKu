package com.chattingku

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun AuthScreen() {
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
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
                        .set(mapOf("name" to displayName))
                }
                .addOnFailureListener(fail)
        } else {
            auth.signInWithEmailAndPassword(email.trim(), password).addOnFailureListener(fail)
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("ChattingKu", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        val full = Modifier.fillMaxWidth()
        if (register) OutlinedTextField(name, { name = it }, full, label = { Text("Nama") }, singleLine = true)
        OutlinedTextField(email, { email = it }, full, label = { Text("Email") }, singleLine = true)
        OutlinedTextField(password, { password = it }, full, label = { Text("Password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(::submit, full, enabled = !loading) { Text(if (register) "Daftar" else "Masuk") }
        TextButton({ register = !register; error = "" }) {
            Text(if (register) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar")
        }
    }
}
