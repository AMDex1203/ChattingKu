package com.chattingku

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val brandBrush = Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))

// Tombol di kanan bawah Beranda. Ditekan: halaman daftar teman masuk dari kanan, seperti WhatsApp.
@Composable
fun BoxScope.FriendButton(friends: List<User>, onChat: (User) -> Unit, onDetail: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val slide = remember { MutableTransitionState(false) }
    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier.align(Alignment.BottomEnd).padding(20.dp).shadow(8.dp, CircleShape).size(58.dp)
            .clip(CircleShape).background(brandBrush).clickable { open = true },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Person, "Daftar teman", Modifier.size(28.dp), Color.White) }

    LaunchedEffect(open) { if (open) slide.targetState = true }
    // setelah animasi keluar selesai, dialog ditutup
    LaunchedEffect(slide.currentState, slide.isIdle) {
        if (open && !slide.targetState && slide.isIdle) open = false
    }

    if (open) Dialog(
        onDismissRequest = { slide.targetState = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialog()
        AnimatedVisibility(
            slide,
            enter = slideInHorizontally(tween(300)) { it },
            exit = slideOutHorizontally(tween(260)) { it }
        ) {
            FriendPage(
                friends, top, bottom,
                onBack = { slide.targetState = false },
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
    // item yang sudah beranimasi tidak diulang saat di-scroll
    val played = remember { mutableSetOf<String>() }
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
            itemsIndexed(list, key = { _, u -> u.id }) { index, u ->
                Box(Modifier.cascade(u.id, index, played)) {
                    PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { onDetail(u.id) }, { onChat(u) })
                }
            }
        }
    }
}

// Muncul berurutan dari atas ke bawah: geser dari kanan sambil memudar, tiap item sedikit lebih lambat
@Composable
private fun Modifier.cascade(id: String, index: Int, played: MutableSet<String>): Modifier {
    val fresh = remember(id) { id !in played }
    val progress = remember(id) { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(id) {
        if (!fresh) return@LaunchedEffect
        played += id
        // menunggu halaman selesai meluncur, lalu item masuk bergiliran
        delay(260L + minOf(index, 12) * 55L)
        progress.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 380f))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationX = (1f - p) * 72.dp.toPx()
        translationY = (1f - p) * 10.dp.toPx()
    }
}
