@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.chattingku

import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.Timestamp
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay
import androidx.compose.foundation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Message(
    val id: String, val senderId: String, val text: String,
    val time: Date, val replyId: String?, val deleted: Boolean
)

private val blue = Brush.linearGradient(listOf(Color(0xFF00A8FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
private val muted = Color(0xFF6B7280)

private fun format(date: Date, pattern: String) =
    SimpleDateFormat(pattern, Locale("id", "ID")).format(date)

@Composable
private fun Wallpaper() {
    Canvas(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFFE3F4FF), Color(0xFFF0F4FF), Color(0xFFF3E9FF)))
        )
    ) {
        val step = 72.dp.toPx()
        var row = 0
        var y = step / 2
        while (y < size.height) {
            var x = if (row % 2 == 0) step / 2 else step
            while (x < size.width) {
                val tint = Color(0xFF0072FF).copy(alpha = 0.07f)
                if (row % 2 == 0) drawCircle(tint, 9.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
                else drawCircle(tint, 4.dp.toPx(), Offset(x, y))
                x += step
            }
            y += step
            row++
        }
    }
}

@Composable
fun ChatScreen(me: String, partner: User, onBack: () -> Unit) {
    val chatId = listOf(me, partner.id).sorted().joinToString("_")
    val ref = remember(chatId) {
        FirebaseFirestore.getInstance().collection("chats").document(chatId).collection("messages")
    }
    var error by remember { mutableStateOf("") }
    var limit by remember(chatId) { mutableStateOf(PAGE) }
    val messages = rememberMessages(chatId, limit, onError = { error = it })
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var toDelete by remember { mutableStateOf<Message?>(null) }
    val list = rememberLazyListState()
    val pop = remember(chatId) { PopTracker() }
    pop.start(messages)
    val db = FirebaseFirestore.getInstance()
    val states = remember(chatId) { db.collection("chats").document(chatId).collection("state") }
    var live by remember { mutableStateOf(partner) }
    var deliveredAt by remember { mutableStateOf(0L) }
    var readAt by remember { mutableStateOf(0L) }
    var typingAt by remember { mutableStateOf(0L) }
    var typing by remember { mutableStateOf(false) }
    var sentTyping by remember { mutableStateOf(0L) }
    val now = rememberNow()
    val online = isOnline(live, now)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun setTyping(on: Boolean) {
        states.document(me).set(
            mapOf("typingAt" to if (on) FieldValue.serverTimestamp() else null), SetOptions.merge()
        )
        sentTyping = if (on) System.currentTimeMillis() else 0L
    }

    DisposableEffect(chatId) {
        val a = db.collection("users").document(partner.id)
            .addSnapshotListener { snap, _ -> if (snap != null && snap.exists()) live = snap.toUser() }
        val b = states.document(partner.id).addSnapshotListener { snap, _ ->
            deliveredAt = snap?.getTimestamp("deliveredAt")?.toDate()?.time ?: 0L
            readAt = snap?.getTimestamp("readAt")?.toDate()?.time ?: 0L
            typingAt = snap?.getTimestamp("typingAt")?.toDate()?.time ?: 0L
        }
        onDispose {
            a.remove()
            b.remove()
            setTyping(false)
        }
    }
    LaunchedEffect(typingAt) {
        typing = typingAt > 0 && System.currentTimeMillis() - typingAt < 30_000
        delay(12_000)
        typing = false
    }
    // Tandai dibaca hanya saat chat benar-benar tampil
    LaunchedEffect(messages) {
        val last = messages.firstOrNull { it.senderId == partner.id } ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val time = Timestamp(last.time)
            states.document(me).set(mapOf("readAt" to time, "deliveredAt" to time), SetOptions.merge())
        }
    }

    DisposableEffect(chatId) {
        NotifyService.openChatWith = partner.id
        onDispose {
            NotifyService.openChatWith = null
        }
    }
    LaunchedEffect(messages.firstOrNull()?.id) { list.animateScrollToItem(0) }
    // muat 30 pesan sebelumnya saat mendekati bagian atas
    val context = androidx.compose.ui.platform.LocalContext.current
    val atTop = messages.size >= limit &&
        (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= messages.size - 3
    LaunchedEffect(atTop) {
        if (atTop) {
            ChatRepository.loadOlder(context, chatId, messages.last().time)
            limit += PAGE
        }
    }
    // geser ke bawah agar gelembung mengetik terlihat, kecuali sedang membaca pesan lama
    LaunchedEffect(typing) { if (typing && list.firstVisibleItemIndex <= 1) list.animateScrollToItem(0) }

    fun author(m: Message) = if (m.senderId == me) "Anda" else partner.name
    fun preview(m: Message?) = when {
        m == null -> "Pesan lama"
        m.deleted -> "Pesan dihapus"
        else -> m.text
    }

    fun send() {
        val body = text.trim()
        if (body.isEmpty()) return
        val data = mutableMapOf<String, Any>(
            "senderId" to me, "text" to body, "time" to FieldValue.serverTimestamp(),
            "expiresAt" to com.google.firebase.Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
        )
        replyTo?.let { data["replyId"] = it.id }
        val message = ref.document()
        message.set(data)
            .addOnSuccessListener { sendPush(chatId, message.id) }
            .addOnFailureListener { error = it.localizedMessage ?: "Gagal mengirim" }
        text = ""
        replyTo = null
        setTyping(false)
    }

    Box(Modifier.fillMaxSize()) {
        Wallpaper()
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
                        .background(blue).statusBarsPadding().padding(8.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali", tint = Color.White)
                    }
                    Avatar(live, 40)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(partner.name, color = Color.White, fontWeight = FontWeight.Bold,
                            fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            VerifiedBadge(partner.id, Color.White)
                        }
                        Text(when {
                                typing -> "sedang mengetik..."
                                online -> "online"
                                else -> lastOnlineText(live, now)
                                    ?: live.about.ifBlank { "Hai, saya pakai ChattingKu" }
                            },
                            color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            bottomBar = {
                Column(Modifier.navigationBarsPadding().imePadding().padding(10.dp)) {
                    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    replyTo?.let { m ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(16.dp))
                                .background(Color.White).padding(start = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Membalas ${author(m)}", color = Color(0xFF0072FF),
                                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(preview(m), maxLines = 1, overflow = TextOverflow.Ellipsis, color = muted, fontSize = 13.sp)
                            }
                            IconButton({ replyTo = null }) { Icon(Icons.Filled.Close, "Batal") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            text, {
                                text = it.take(1000)
                                if (text.isBlank()) setTyping(false)
                                else if (System.currentTimeMillis() - sentTyping > 10_000) setTyping(true)
                            }, Modifier.weight(1f),
                            placeholder = { Text("Tulis pesan", fontSize = 14.sp) }, maxLines = 4,
                            textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                            shape = RoundedCornerShape(28.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(46.dp).clip(CircleShape).background(blue).clickable(onClick = ::send),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.Send, "Kirim", Modifier.size(20.dp), tint = Color.White)
                        }
                    }
                }
            }
        ) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp),
                state = list, reverseLayout = true
            ) {
                item(key = "typing") { TypingBubble(typing) }
                itemsIndexed(messages, key = { _, m -> m.id }) { i, msg ->
                    val day = format(msg.time, "d MMMM yyyy")
                    val older = messages.getOrNull(i + 1)
                    // pesan lain ikut bergeser halus, pesan baru memantul masuk
                    Column(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null).fillMaxWidth().popIn(msg, msg.senderId == me, pop)) {
                        if (older == null || format(older.time, "d MMMM yyyy") != day) {
                            Text(
                                day, fontSize = 11.sp, color = muted,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(8.dp)
                                    .clip(CircleShape).background(Color.White).padding(10.dp, 3.dp)
                            )
                        }
                        Bubble(
                            msg, mine = msg.senderId == me,
                            status = when {
                                msg.time.time <= readAt -> 2
                                msg.time.time <= deliveredAt -> 1
                                else -> 0
                            },
                            quote = msg.replyId?.let { id ->
                                val original = messages.firstOrNull { it.id == id }
                                (original?.let(::author) ?: "Balasan") to preview(original)
                            },
                            onReply = { replyTo = msg },
                            onDelete = { toDelete = msg }
                        )
                    }
                }
            }
        }
    }

    toDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Hapus untuk semua orang?") },
            text = { Text("Pesan ini akan hilang dari kedua pihak.") },
            confirmButton = {
                TextButton({
                    ref.document(m.id)
                        .update(mapOf("text" to "", "deleted" to true, "replyId" to FieldValue.delete()))
                        .addOnFailureListener { error = it.localizedMessage ?: "Gagal menghapus" }
                    toDelete = null
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun Bubble(
    msg: Message, mine: Boolean, status: Int, quote: Pair<String, String>?,
    onReply: () -> Unit, onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(
        topStart = 16.dp, topEnd = 16.dp,
        bottomStart = if (mine) 16.dp else 4.dp, bottomEnd = if (mine) 4.dp else 16.dp
    )
    val content = if (mine) Color.White else Color(0xFF1F2937)
    val faded = content.copy(alpha = 0.7f)

    // Geser seperti WhatsApp: pesan lawan -> ke kanan, pesan sendiri -> ke kiri
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val trigger = with(density) { 56.dp.toPx() }
    val maxPull = with(density) { 80.dp.toPx() }
    val dx = remember { Animatable(0f) }
    var fired by remember { mutableStateOf(false) }
    val dir = if (mine) -1f else 1f
    val progress = (abs(dx.value) / trigger).coerceIn(0f, 1f)

    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        if (progress > 0f) {
            Box(
                Modifier.align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 8.dp).size(30.dp).clip(CircleShape)
                    .graphicsLayer { alpha = progress; scaleX = 0.5f + 0.5f * progress; scaleY = 0.5f + 0.5f * progress }
                    .background(Color(0x220072FF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Balas", Modifier.size(18.dp), Color(0xFF0072FF))
            }
        }
        Box(
            Modifier.offset { IntOffset(dx.value.roundToInt(), 0) }
                .pointerInput(msg.id, msg.deleted) {
                    if (msg.deleted) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { fired = false },
                        onDragEnd = {
                            if (fired) onReply()
                            scope.launch { dx.animateTo(0f) }
                        },
                        onDragCancel = { scope.launch { dx.animateTo(0f) } },
                        onHorizontalDrag = { change, amount ->
                            val next = (dx.value + amount * 0.6f)
                            val clamped = if (dir > 0) next.coerceIn(0f, maxPull) else next.coerceIn(-maxPull, 0f)
                            if (clamped != dx.value) {
                                change.consume()
                                scope.launch { dx.snapTo(clamped) }
                            }
                            if (!fired && abs(clamped) >= trigger) {
                                fired = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    )
                }
        ) {
            Column(
                Modifier.widthIn(max = 270.dp).clip(shape)
                    .then(if (mine) Modifier.background(blue) else Modifier.background(Color.White))
                    // tekan lama hanya untuk menu hapus di pesan sendiri
                    .then(if (mine && !msg.deleted) Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true }) else Modifier)
                    .padding(12.dp, 7.dp)
            ) {
                if (quote != null && !msg.deleted) {
                    Column(
                        Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(8.dp))
                            .background(content.copy(alpha = 0.12f)).padding(8.dp, 4.dp)
                    ) {
                        Text(quote.first, color = content, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(quote.second, color = faded, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(if (msg.deleted) "Pesan telah dihapus" else msg.text,
                    color = if (msg.deleted) faded else content,
                    fontSize = 14.sp, lineHeight = 19.sp)
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    Text(format(msg.time, "HH:mm"), color = faded, fontSize = 10.sp)
                    if (mine && !msg.deleted) {
                        // 0 = terkirim (1), 1 = sampai (2), 2 = dibaca (2 biru muda)
                        val tint = if (status == 2) Color(0xFF7DF9FF) else faded
                        Box(Modifier.padding(start = 3.dp).width(17.dp)) {
                            Icon(Icons.Filled.Check, null, Modifier.size(12.dp), tint)
                            if (status > 0) Icon(Icons.Filled.Check, null,
                                Modifier.padding(start = 4.dp).size(12.dp), tint)
                        }
                    }
                }
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                if (mine) DropdownMenuItem(
                    text = { Text("Hapus untuk semua orang") },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
}
