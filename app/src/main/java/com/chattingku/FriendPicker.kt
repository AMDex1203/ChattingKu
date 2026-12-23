package com.chattingku

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

// Posisi panel teman (0 = tertutup, 1 = terbuka penuh), dibaca layar utama agar ikut bergeser.
// Layar utama membaca nilai animasi yang sama dengan panel, jadi keduanya selalu seirama.
object FriendPanel {
    var source by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    val progress: Float get() = source?.value ?: 0f
}

// Kurva gerak perpindahan layar ala Android/WhatsApp: cepat di awal lalu melambat halus
private val enterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val exitEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

private val brandBrush = Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))

// Tombol di kanan bawah Beranda. Ditekan: halaman daftar teman masuk dari kanan, seperti WhatsApp.
@Composable
fun BoxScope.FriendButton(friends: List<User>, onChat: (User) -> Unit, onDetail: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // layar utama membaca posisi panel dari animasi ini
    DisposableEffect(progress) {
        FriendPanel.source = progress
        onDispose { FriendPanel.source = null }
    }
    // panel sudah tertutup (atau pindah ke chat): posisi dikembalikan ke awal
    LaunchedEffect(open) { if (!open) progress.snapTo(0f) }

    fun close() {
        scope.launch {
            progress.animateTo(0f, tween(300, easing = exitEasing))
            open = false
        }
    }

    Box(
        Modifier.align(Alignment.BottomEnd).padding(bottom = LocalFooterSpace.current).padding(20.dp).shadow(8.dp, CircleShape).size(58.dp)
            .clip(CircleShape).background(brandBrush).clickable { open = true },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Person, "Daftar teman", Modifier.size(28.dp), Color.White) }

    if (open) Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialog()
        // animasi baru mulai setelah jendela dialog siap, supaya frame pertama yang lambat tidak memakan durasinya
        LaunchedEffect(Unit) {
            withFrameNanos { }
            progress.animateTo(1f, tween(350, easing = enterEasing))
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = (1f - progress.value) * size.width }) {
            FriendPage(
                friends, top, bottom,
                onBack = { close() },
                onChat = { open = false; onChat(it) },
                onDetail = { open = false; onDetail(it) }
            )
        }
    }
}

@Composable
private fun FriendPage(
    friends: List<User>, top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit, onChat: (User) -> Unit, onDetail: (String) -> Unit
) {
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    BackHandler { if (searching) { searching = false; query = "" } else onBack() }
    val list = friends.sortedBy { it.name.lowercase() }
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFE8F2FF), Color(0xFFF1ECFF))))
    ) {
        Row(
            Modifier.fillMaxWidth().background(brandBrush).height(64.dp + top).padding(top = top).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton({ if (searching) { searching = false; query = "" } else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali", tint = Color.White)
            }
            if (searching) BasicTextField(
                query, { query = it }, Modifier.weight(1f).padding(horizontal = 6.dp), singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontSize = 18.sp, color = Color.White),
                cursorBrush = SolidColor(Color.White),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text("Cari teman…", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
                        inner()
                    }
                }
            ) else Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text("Pilih teman", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${friends.size} teman", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            }
            IconButton({ if (searching) query = "" else searching = true }) {
                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Cari", tint = Color.White)
            }
        }
        if (list.isEmpty()) Text(
            if (friends.isEmpty()) "Belum ada teman." else "Teman tidak ditemukan.",
            Modifier.padding(24.dp), color = Color(0xFF6B7280)
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 12.dp)) {
            items(list, key = { it.id }) { u ->
                PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { onDetail(u.id) }, { onChat(u) })
            }
        }
    }
}
