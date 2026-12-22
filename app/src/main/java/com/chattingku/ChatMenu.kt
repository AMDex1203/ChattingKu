package com.chattingku

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

// ---------------- Blokir (hanya berlaku di HP ini) ----------------
// Selama diblokir: tidak ada notifikasi, pesan baru dari kontak itu disembunyikan, dan tidak bisa mengirim pesan.
// Pesan yang masuk selama diblokir tetap tersembunyi walau blokir dibuka lagi.
object ChatBlocks {
    var version by mutableIntStateOf(0)
        private set

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("chat_blocks", Context.MODE_PRIVATE)

    // rentang "dari:sampai;dari:" (sampai kosong = masih diblokir)
    private fun ranges(c: Context, chat: String): List<Pair<Long, Long>> =
        (prefs(c).getString("r_$chat", "") ?: "").split(';').filter { it.isNotBlank() }.mapNotNull { part ->
            val ab = part.split(':')
            ab.getOrNull(0)?.toLongOrNull()?.let { from -> from to (ab.getOrNull(1)?.toLongOrNull() ?: Long.MAX_VALUE) }
        }

    private fun save(c: Context, chat: String, list: List<Pair<Long, Long>>) {
        val text = list.joinToString(";") { "${it.first}:${if (it.second == Long.MAX_VALUE) "" else it.second.toString()}" }
        prefs(c).edit().putString("r_$chat", text).apply()
    }

    fun isBlocked(c: Context, chat: String): Boolean =
        version.let { ranges(c, chat).lastOrNull()?.second == Long.MAX_VALUE }

    fun block(c: Context, chat: String, partnerId: String) {
        val list = ranges(c, chat).toMutableList()
        if (list.lastOrNull()?.second == Long.MAX_VALUE) return
        list.add(System.currentTimeMillis() to Long.MAX_VALUE)
        prefs(c).edit().putString("p_$chat", partnerId).apply()
        save(c, chat, list)
        version++
    }

    fun unblock(c: Context, chat: String) {
        val list = ranges(c, chat).toMutableList()
        val last = list.lastOrNull() ?: return
        if (last.second != Long.MAX_VALUE) return
        list[list.lastIndex] = last.first to System.currentTimeMillis()
        save(c, chat, list)
        version++
    }

    // pesan kontak yang masuk selama diblokir disaring keluar
    fun visible(c: Context, chat: String, list: List<Message>): List<Message> {
        val r = ranges(c, chat)
        if (r.isEmpty()) return list
        val partner = prefs(c).getString("p_$chat", null) ?: return list
        return list.filterNot { m -> m.senderId == partner && r.any { m.time.time > it.first && m.time.time <= it.second } }
    }
}

// ---------------- Menu titik tiga ----------------
@Composable
fun ChatOverflowMenu(
    expanded: Boolean, blocked: Boolean, onDismiss: () -> Unit,
    onSearch: () -> Unit, onContact: () -> Unit, onClear: () -> Unit, onBlock: () -> Unit, onExport: () -> Unit
) {
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) more = false }
    DropdownMenu(expanded, onDismiss, Modifier.widthIn(min = 230.dp)) {
        if (!more) {
            DropdownMenuItem(text = { Text("Search") }, onClick = { onDismiss(); onSearch() })
            DropdownMenuItem(text = { Text("View Contact") }, onClick = { onDismiss(); onContact() })
            // fitur menyusul: tampil redup dan tidak bisa diketuk
            DropdownMenuItem(
                text = { Text("Chat Theme") }, onClick = {}, enabled = false,
                trailingIcon = { Text("Segera", fontSize = 12.sp, color = Color(0xFF9CA3AF)) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("More") }, onClick = { more = true },
                trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
            )
        } else {
            DropdownMenuItem(
                text = { Text("More") }, onClick = { more = false },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            )
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Clear Chat") }, onClick = { onDismiss(); onClear() })
            DropdownMenuItem(
                text = { Text(if (blocked) "Unblock" else "Block", color = if (blocked) Color(0xFF0072FF) else Color(0xFFE53935)) },
                onClick = { onDismiss(); onBlock() }
            )
            DropdownMenuItem(text = { Text("Export Chat") }, onClick = { onDismiss(); onExport() })
        }
    }
}

// ---------------- Pencarian di dalam chat ----------------
@Composable
fun ChatSearchBar(
    modifier: Modifier, query: String, onQuery: (String) -> Unit, total: Int, position: Int,
    onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Tutup pencarian", tint = Color.White) }
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Search…", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp)
            BasicTextField(
                query, onQuery, Modifier.fillMaxWidth().focusRequester(focus),
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                singleLine = true, cursorBrush = SolidColor(Color.White)
            )
        }
        if (query.isNotBlank()) Text(
            if (total == 0) "0" else "$position/$total",
            color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp)
        )
        val tint = Color.White.copy(alpha = if (total > 0) 1f else 0.4f)
        IconButton(onPrev, enabled = total > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Pesan lebih lama", tint = tint) }
        IconButton(onNext, enabled = total > 0) { Icon(Icons.Filled.KeyboardArrowDown, "Pesan lebih baru", tint = tint) }
    }
}

// sorot kata yang dicari di dalam teks pesan; yang sedang dipilih lebih mencolok
fun AnnotatedString.Builder.appendHighlighted(body: String, query: String, current: Boolean) {
    val q = query.trim()
    if (q.isEmpty()) { append(body); return }
    var start = 0
    while (true) {
        val i = body.indexOf(q, start, ignoreCase = true)
        if (i < 0) break
        append(body.substring(start, i))
        withStyle(SpanStyle(background = if (current) Color(0xFFFF9800) else Color(0xFFFFE082), color = Color(0xFF1F2937))) {
            append(body.substring(i, i + q.length))
        }
        start = i + q.length
    }
    append(body.substring(start))
}

// ---------------- Pengganti kolom pesan saat kontak diblokir ----------------
@Composable
fun BlockedBar(name: String, onUnblock: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White)
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Anda memblokir $name", Modifier.weight(1f), color = Color(0xFF6B7280), fontSize = 14.sp)
        TextButton(onUnblock) { Text("BUKA BLOKIR", color = Color(0xFF0072FF), fontWeight = FontWeight.Bold) }
    }
}

// ---------------- View Contact ----------------
@Composable
fun ContactInfoDialog(user: User, onDismiss: () -> Unit) {
    var username by remember(user.id) { mutableStateOf("") }
    // dibaca sekali saat dialog dibuka
    LaunchedEffect(user.id) {
        FirebaseFirestore.getInstance().collection("users").document(user.id).getL("PM/lihat-kontak")
            .addOnSuccessListener { username = it.getString("username").orEmpty() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Avatar(user, 96)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(user.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                        color = Color(0xFF1F2937))
                    VerifiedBadge(user.id)
                }
                if (username.isNotBlank()) Text("@$username", color = Color(0xFF0072FF))
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFF3F6FB)).padding(16.dp)
                ) {
                    Text("About", color = Color(0xFF6B7280), fontSize = 12.sp)
                    Text(user.about.ifBlank { "Hai, saya pakai ChattingKu" }, color = Color(0xFF1F2937))
                }
                TextButton(onDismiss) { Text("Tutup") }
            }
        }
    }
}

// ---------------- Export Chat ----------------
object ChatExport {
    // Menyusun file .txt dari pesan yang tampil di HP ini lalu membuka menu bagikan
    suspend fun share(context: Context, partnerName: String, me: String, list: List<Message>) {
        if (list.isEmpty()) {
            Toast.makeText(context, "Tidak ada pesan untuk diekspor", Toast.LENGTH_SHORT).show()
            return
        }
        val file = withContext(Dispatchers.IO) {
            val fmt = SimpleDateFormat("dd/MM/yy HH.mm", Locale("id", "ID"))
            val sb = StringBuilder()
            list.sortedBy { it.time }.forEach { m ->
                val who = if (m.senderId == me) "Anda" else partnerName
                val body = when {
                    m.deleted -> "Pesan ini telah dihapus"
                    isVoice(m.text) -> "<Pesan suara>"
                    isImage(m.text) -> "<Foto>"
                    else -> m.text
                }
                sb.append(fmt.format(m.time)).append(" - ").append(who).append(": ").append(body).append('\n')
            }
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            val safe = partnerName.replace(Regex("[^A-Za-z0-9 _.-]"), "_")
            File(dir, "Chat ChattingKu dengan $safe.txt").also { it.writeText(sb.toString()) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export Chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
