@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.chattingku

import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.Timestamp
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.Placeholder
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
// Header chat memakai gradient yang sama dengan header Beranda
private val headerBrush = Brush.linearGradient(
    listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF))
)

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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(me: String, partner: User, onBack: () -> Unit) {
    val chatId = listOf(me, partner.id).sorted().joinToString("_")
    val soundContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(Unit) { ChatSounds.load(soundContext) }
    val ref = remember(chatId) {
        FirebaseFirestore.getInstance().collection("chats").document(chatId).collection("messages")
    }
    var error by remember { mutableStateOf("") }
    var limit by remember(chatId) { mutableStateOf(PAGE) }
    val (voice, record) = rememberVoiceRecorder(me, chatId)
    val images = rememberImageSender(me, chatId)
    val sendScope = rememberCoroutineScope()
    val pickImage = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) sendScope.launch { images.send(uri) }
    }
    val loaded = rememberMessages(chatId, limit, onError = { error = it })
    // pesan suara yang sedang diunggah tampil lebih dulu sebagai gelembung sementara
    val messages = remember(
        loaded, voice.uploading, voice.uploadSeconds, voice.uploadLevels, images.uploading, images.width, images.height
    ) {
        buildList {
            if (images.uploading) add(
                Message(UPLOADING_IMAGE_ID, me, uploadingImageText(images.width, images.height), Date(), null, false)
            )
            if (voice.uploading) add(
                Message(UPLOADING_VOICE_ID, me, uploadingVoiceText(voice.uploadSeconds, voice.uploadLevels), Date(), null, false)
            )
            addAll(loaded)
        }
    }
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var toDelete by remember { mutableStateOf<Message?>(null) }
    val list = rememberLazyListState()
    val pop = remember(chatId) { PopTracker() }
    pop.start(messages)
    val db = FirebaseFirestore.getInstance()
    val states = remember(chatId) { db.collection("chats").document(chatId).collection("state") }
    var live by remember { mutableStateOf(partner) }
    ReceiptCache.init(LocalContext.current)
    var deliveredAt by remember(chatId) { mutableStateOf(ReceiptCache.delivered(chatId)) }
    var readAt by remember(chatId) { mutableStateOf(ReceiptCache.read(chatId)) }
    var typingAt by remember { mutableStateOf(0L) }
    val blockContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val blockedByPartner = ChatBlocks.blockedBy(blockContext, chatId)
    // selama salah satu memblokir: tanpa "online", "terakhir dilihat", dan "mengetik"
    val anyBlock = blockedByPartner || ChatBlocks.isBlocked(blockContext, chatId)
    var typing by remember { mutableStateOf(false) }
    var typingActive by remember { mutableStateOf(false) } // teman sudah diberi tahu kita sedang mengetik
    var lastTypingWrite by remember { mutableStateOf(0L) }
    val now = rememberNow()
    val online = isOnline(live, now)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun writeTyping(on: Boolean, time: Long) {
        if (on && anyBlock) return
        states.document(me).setL(
            mapOf("typingAt" to if (on) FieldValue.serverTimestamp() else null), "PM/status-mengetik", SetOptions.merge()
        )
        lastTypingWrite = time
    }

    // Maksimal 1 tulis per 3 detik. Mulai mengetik langsung ditulis, lalu disegarkan tiap 10 detik.
    fun typingChanged(blank: Boolean) {
        val time = System.currentTimeMillis()
        if (blank) {
            if (typingActive) {
                typingActive = false
                if (time - lastTypingWrite >= 3_000) writeTyping(false, time)
            }
        } else if (!typingActive) {
            if (time - lastTypingWrite >= 3_000) {
                typingActive = true
                writeTyping(true, time)
            }
        } else if (time - lastTypingWrite >= 10_000) {
            writeTyping(true, time)
        }
    }

    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    DebugPanel("PRIVATE MESSAGE", "dengan ${partner.name} | chat $chatId")
    DisposableEffect(chatId) {
        onDispose {
            ChatBackup.backupSoon(appContext, 3_000) // simpan ke file .bak setelah PM ditutup
        }
    }

    // samakan tanda blokir di server dengan di HP (mis. blokir lama atau setelah pasang ulang)
    LaunchedEffect(chatId) {
        states.document(me).getL("PM/cek-blokir").addOnSuccessListener {
            val local = ChatBlocks.isBlocked(appContext, chatId)
            if ((it.getBoolean("blocked") == true) != local) ChatBlocks.publish(chatId, local)
        }
    }

    // listener PM dicabut saat aplikasi ke latar dan dipasang ulang sekali saat kembali
    OnlyWhenStarted(chatId) {
        val a = db.collection("users").document(partner.id)
            .listenL("PM/profil-teman") { snap, _ -> if (snap != null && snap.exists()) live = snap.toUser() }
        val b = states.document(partner.id).listenL("PM/status-baca-teman") { snap, _ ->
            ReceiptCache.update(
                chatId,
                snap?.getTimestamp("deliveredAt")?.toDate()?.time ?: 0L,
                snap?.getTimestamp("readAt")?.toDate()?.time ?: 0L
            )
            deliveredAt = ReceiptCache.delivered(chatId)
            readAt = ReceiptCache.read(chatId)
            typingAt = snap?.getTimestamp("typingAt")?.toDate()?.time ?: 0L
            if (snap != null) ChatBlocks.setBlockedBy(blockContext, chatId, snap.getBoolean("blocked") == true)
        }
        listOf(a, b)
    }
    DisposableEffect(chatId) {
        // keluar dari PM saat masih tercatat mengetik: bersihkan sekali
        onDispose { if (typingActive) writeTyping(false, System.currentTimeMillis()) }
    }
    LaunchedEffect(typingAt) {
        typing = typingAt > 0 && System.currentTimeMillis() - typingAt < 30_000
        delay(12_000)
        typing = false
    }
    // "mengetik" hilang begitu pesan dari teman sudah masuk
    val partnerLast = messages.firstOrNull { it.senderId == partner.id }
    val showTyping = !anyBlock && typing && (partnerLast == null || partnerLast.time.time < typingAt)
    // Tandai dibaca hanya saat chat benar-benar tampil
    LaunchedEffect(messages) {
        val last = messages.firstOrNull { it.senderId == partner.id } ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // tulis hanya bila ada pesan lawan yang lebih baru dari yang pernah ditandai
            if (ReceiptCache.shouldWriteRead(chatId, last.time.time)) {
                val time = Timestamp(last.time)
                states.document(me).setL(mapOf("readAt" to time, "deliveredAt" to time), "PM/tandai-dibaca", SetOptions.merge())
            }
        }
    }

    DisposableEffect(chatId) {
        NotifyService.openChatWith = partner.id
        onDispose {
            NotifyService.openChatWith = null
        }
    }
    // selama chat baru dibuka, posisi langsung diatur tanpa animasi agar tidak melompat
    var settled by remember(chatId) { mutableStateOf(false) }
    LaunchedEffect(chatId) {
        kotlinx.coroutines.delay(1200)
        settled = true
    }
    // pesan masuk dari teman: bunyi setelah chat selesai dimuat, riwayat lama tidak berbunyi
    val newest = messages.firstOrNull()
    LaunchedEffect(newest?.id) {
        if (settled && newest != null && newest.senderId != me) ChatSounds.play(soundContext, ChatSound.INCOMING)
    }
    // gelembung "mengetik" muncul
    LaunchedEffect(showTyping) { if (showTyping) ChatSounds.play(soundContext, ChatSound.TYPING) }
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (settled) list.animateScrollToItem(0) else list.scrollToItem(0)
    }
    // muat 30 pesan sebelumnya saat mendekati bagian atas
    val context = androidx.compose.ui.platform.LocalContext.current
    val atTop = messages.size >= limit &&
        (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= messages.size - 3
    LaunchedEffect(atTop) {
        if (atTop) {
            // database lokal dan file .bak dipakai dulu; server hanya bila pesan lama benar-benar belum ada
            val next = limit + PAGE
            ChatRepository.ensureOlder(context, chatId, next)
            limit = next
        }
    }
    // geser ke bawah agar gelembung mengetik terlihat, kecuali sedang membaca pesan lama
    LaunchedEffect(showTyping) { if (showTyping && list.firstVisibleItemIndex <= 1) list.animateScrollToItem(0) }

    // ---- menu titik tiga: Search, View Contact, Chat Theme, More (Clear Chat, Block, Export Chat) ----
    val menuScope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var showContact by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") } // "clear" atau "block"
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var matchPos by remember { mutableStateOf(0) }
    val blocked = ChatBlocks.isBlocked(context, chatId)
    // hanya pesan yang sudah dimuat; urutan 0 = paling baru
    val matches = remember(messages, query, searching) {
        val q = query.trim()
        if (!searching || q.isEmpty()) emptyList()
        else messages.indices.filter { i ->
            messages[i].let { !it.deleted && !isVoice(it.text) && !isImage(it.text) && it.text.contains(q, ignoreCase = true) }
        }
    }
    LaunchedEffect(query) { matchPos = 0 }
    // item 0 adalah gelembung mengetik, pesan dimulai dari indeks 1
    LaunchedEffect(query, matchPos, matches.size) {
        matches.getOrNull(matchPos)?.let { list.animateScrollToItem(it + 1) }
    }
    androidx.activity.compose.BackHandler(searching) { searching = false; query = "" }
    fun exportChat() {
        menuScope.launch {
            val all = ChatRepository.load(context, chatId, Int.MAX_VALUE)
            val cleared = ChatPrefs.cleared(context, chatId)
            ChatExport.share(context, partner.name, me,
                ChatBlocks.visible(context, chatId, all.filter { it.time.time > cleared }))
        }
    }

    fun author(m: Message) = if (m.senderId == me) "Anda" else partner.name
    fun preview(m: Message?) = when {
        m == null -> "Pesan lama"
        m.deleted -> "Pesan dihapus"
        else -> voiceLabel(m.text)
    }
    var showEmoji by remember { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val field = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // mengetuk kolom pesan menutup panel emoji dan memunculkan keyboard
    LaunchedEffect(field) {
        field.interactions.collect {
            if (it is androidx.compose.foundation.interaction.PressInteraction.Press) showEmoji = false
        }
    }
    androidx.activity.compose.BackHandler(showEmoji) { showEmoji = false }

    fun send() {
        val body = text.trim()
        if (body.isEmpty() || blocked || blockedByPartner) return
        val data = mutableMapOf<String, Any>(
            "senderId" to me, "text" to body, "time" to FieldValue.serverTimestamp(),
            "expiresAt" to com.google.firebase.Timestamp(Date(System.currentTimeMillis() + 30L * 86_400_000))
        )
        replyTo?.let { data["replyId"] = it.id }
        val message = ref.document()
        ChatRepository.unsent[message.id] = true
        message.setL(data, "PM/kirim-pesan")
            .addOnSuccessListener { ChatRepository.unsent.remove(message.id); sendPush(chatId, message.id) }
            .addOnFailureListener { ChatRepository.unsent.remove(message.id); error = it.localizedMessage ?: "Gagal mengirim" }
        text = ""
        replyTo = null
        ChatSounds.play(soundContext, ChatSound.SEND)
        // pesan terkirim: teman otomatis berhenti melihat "mengetik"; timer di-reset tanpa menulis
        typingActive = false
        lastTypingWrite = 0L
    }

    Box(Modifier.fillMaxSize()) {
        Wallpaper()
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                val statusText = when {
                    showTyping -> "sedang mengetik..."
                    anyBlock -> live.about.ifBlank { "Hai, saya pakai ChattingKu" }
                    online -> "online"
                    else -> lastOnlineText(live, now) ?: live.about.ifBlank { "Hai, saya pakai ChattingKu" }
                }
                val statusColor = when {
                    showTyping -> Color(0xFF7DD3FC)
                    online && !anyBlock -> Color(0xFF4ADE80)
                    else -> Color.White.copy(alpha = 0.7f)
                }
                // header persegi biasa (tanpa lengkungan), dengan bayangan tipis sebagai pemisah
                if (searching) ChatSearchBar(
                    Modifier.fillMaxWidth().shadow(4.dp).background(headerBrush).statusBarsPadding()
                        .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    query, { query = it }, matches.size, if (matches.isEmpty()) 0 else matchPos + 1,
                    onPrev = { if (matches.isNotEmpty()) matchPos = (matchPos + 1) % matches.size },
                    onNext = { if (matches.isNotEmpty()) matchPos = (matchPos - 1 + matches.size) % matches.size },
                    onClose = { searching = false; query = "" }
                ) else Row(
                    Modifier.fillMaxWidth().shadow(4.dp)
                        .background(headerBrush).statusBarsPadding()
                        .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onBack) {
                        Icon(Fa.ArrowBack, "Kembali", tint = Color.White)
                    }
                    Avatar(live, 42)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(partner.name, color = Color.White, fontWeight = FontWeight.Bold,
                                fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            VerifiedBadge(partner.id, Color.White)
                        }
                        Text(statusText, color = statusColor, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // fitur belum tersedia: tombol redup, ketukan hanya menampilkan info
                    ComingSoonButton(CallIcon, "Telepon", Color.White)
                    ComingSoonButton(VideoCallIcon, "Video call", Color.White)
                    Box {
                        IconButton({ menuOpen = true }) { Icon(Fa.MoreVert, "Menu", tint = Color.White) }
                        ChatOverflowMenu(
                            menuOpen, blocked, { menuOpen = false },
                            onSearch = { searching = true },
                            onContact = { showContact = true },
                            onClear = { confirm = "clear" },
                            onBlock = { if (blocked) ChatBlocks.unblock(context, chatId) else confirm = "block" },
                            onExport = { exportChat() }
                        )
                    }
                }
            },
            bottomBar = {
                Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    if (blocked) BlockedBar(partner.name) { ChatBlocks.unblock(context, chatId) }
                    else if (blockedByPartner) BlockNotice(
                        "Anda tidak dapat mengirim pesan",
                        "Akun ini tidak lagi menerima pesan dari Anda."
                    ) else {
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
                                Text(preview(m), maxLines = 1, overflow = TextOverflow.Ellipsis, color = muted)
                            }
                            IconButton({ replyTo = null }) { Icon(Fa.Close, "Batal") }
                        }
                    }
                    if (voice.active) RecordingBar(voice) else Row(verticalAlignment = Alignment.CenterVertically) {
                        // BasicTextField agar tinggi kolom bisa lebih ramping dari bawaan TextField
                        BasicTextField(
                            text, {
                                text = it.take(1000)
                                typingChanged(text.isBlank())
                            },
                            Modifier.weight(1f).heightIn(min = 46.dp),
                            textStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 22.sp, color = Color(0xFF1F2937)),
                            maxLines = 4, interactionSource = field,
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFF0072FF)),
                            decorationBox = { inner ->
                                TextFieldDefaults.DecorationBox(
                                    value = text, innerTextField = inner, enabled = true, singleLine = false,
                                    visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                                    interactionSource = field,
                                    placeholder = { Text("Tulis pesan", fontSize = 16.sp, lineHeight = 22.sp) },
                                    leadingIcon = {
                                        IconButton({
                                            showEmoji = !showEmoji
                                            if (showEmoji) keyboard?.hide() else keyboard?.show()
                                        }, Modifier.size(36.dp)) { EmojiToggleIcon(showEmoji, muted) }
                                    },
                                    trailingIcon = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            ComingSoonButton(AttachFileIcon, "Kirim file", muted, 36.dp, 22.dp)
                                            Box(
                                                Modifier.size(36.dp).clip(CircleShape).clickable(enabled = !images.uploading) {
                                                    pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                                                },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(ImageIcon, "Kirim gambar", Modifier.size(22.dp),
                                                    if (images.uploading) muted.copy(alpha = 0.45f) else muted)
                                            }
                                            Spacer(Modifier.width(4.dp))
                                        }
                                    },
                                    shape = RoundedCornerShape(26.dp),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    ),
                                    contentPadding = PaddingValues(start = 6.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
                                )
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(47.dp).clip(CircleShape).background(blue)
                            .clickable { if (text.isBlank()) record() else send() },
                            contentAlignment = Alignment.Center) {
                            if (text.isBlank()) MicIcon(Color.White)
                            else Icon(Fa.Send, "Kirim", tint = Color.White)
                        }
                    }
                    if (showEmoji && !voice.active) EmojiPanel(
                        onPick = { text = (text + it).take(1000); typingChanged(text.isBlank()) },
                        onDelete = { text = dropLastEmoji(text); typingChanged(text.isBlank()) }
                    )
                    }
                }
            }
        ) { pad ->
            CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp),
                state = list, reverseLayout = true
            ) {
                item(key = "typing") { TypingBubble(showTyping) }
                itemsIndexed(messages, key = { _, m -> m.id }) { i, msg ->
                    val day = format(msg.time, "d MMMM yyyy")
                    val older = messages.getOrNull(i + 1)
                    // pesan lain ikut bergeser halus, pesan baru memantul masuk
                    Column((if (settled) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null) else Modifier).fillMaxWidth().popIn(msg, msg.senderId == me, pop)) {
                        if (older == null || format(older.time, "d MMMM yyyy") != day) {
                            Text(
                                day, fontSize = 12.sp, color = muted,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)
                                    .clip(RoundedCornerShape(8.dp)).background(Color.White).padding(10.dp, 4.dp)
                            )
                        }
                        // hanya gelembungnya yang bergeser, tanggal tetap di tempat
                        Box(Modifier.fillMaxWidth()
                            .swipeReply(msg.senderId == me, enabled = !msg.deleted) { replyTo = msg }) {
                        Bubble(
                            msg, mine = msg.senderId == me, partner = partner,
                            first = older == null || older.senderId != msg.senderId || format(older.time, "d MMMM yyyy") != day,
                            status = when {
                                msg.id in ChatRepository.unsent || msg.id == UPLOADING_VOICE_ID ||
                                    msg.id == UPLOADING_IMAGE_ID -> -1
                                msg.time.time <= readAt -> 2
                                msg.time.time <= deliveredAt -> 1
                                else -> 0
                            },
                            quote = msg.replyId?.let { id ->
                                val original = messages.firstOrNull { it.id == id }
                                (original?.let(::author) ?: "Balasan") to preview(original)
                            },
                            // gelembung sementara belum punya dokumen di server: tidak bisa dibalas atau dihapus
                            onReply = { if (msg.id != UPLOADING_VOICE_ID && msg.id != UPLOADING_IMAGE_ID) replyTo = msg },
                            onDelete = { if (msg.id != UPLOADING_VOICE_ID && msg.id != UPLOADING_IMAGE_ID) toDelete = msg },
                            uploadProgress = when (msg.id) {
                                UPLOADING_VOICE_ID -> voice.uploadProgress
                                UPLOADING_IMAGE_ID -> images.uploadProgress
                                else -> null
                            },
                            highlight = if (searching) query.trim() else "",
                            isCurrent = searching && matches.getOrNull(matchPos) == i
                        )
                        }
                    }
                }
            }
            }
        }
    }

    if (showContact) ContactInfoDialog(live) { showContact = false }
    if (confirm.isNotEmpty()) AlertDialog(
        onDismissRequest = { confirm = "" },
        title = { Text(if (confirm == "block") "Block ${partner.name}?" else "Clear Chat?") },
        text = {
            Text(
                if (confirm == "block")
                    "Anda tidak akan menerima pesan atau notifikasi dari kontak ini. Kontak ini akan melihat bahwa Anda tidak menerima pesan darinya."
                else "Pesan dengan ${partner.name} dihapus dari HP ini saja."
            )
        },
        confirmButton = {
            TextButton({
                if (confirm == "block") ChatBlocks.block(context, chatId, partner.id)
                else ChatRepository.clearChat(context, chatId)
                confirm = ""
            }) { Text(if (confirm == "block") "Blokir" else "Hapus", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ confirm = "" }) { Text("Batal") } }
    )

    toDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Hapus untuk semua orang?") },
            text = { Text("Pesan ini akan hilang dari kedua pihak.") },
            confirmButton = {
                TextButton({
                    ref.document(m.id)
                        .updateL(mapOf("text" to "", "deleted" to true, "replyId" to FieldValue.delete()), "PM/hapus-untuk-semua")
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
    partner: User, first: Boolean, onReply: () -> Unit, onDelete: () -> Unit,
    highlight: String = "", isCurrent: Boolean = false, uploadProgress: Float? = null
) {
    var menu by remember { mutableStateOf(false) }
    // gaya WhatsApp: sudut 8dp, pesan pertama dalam satu rangkaian punya "ekor" di sudut atas
    val corner = 18.dp
    val shape = RoundedCornerShape(
        topStart = if (!mine && first) 0.dp else corner, topEnd = if (mine && first) 0.dp else corner,
        bottomStart = corner, bottomEnd = corner
    )
    val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.8f).dp
    val content = if (mine) Color.White else Color(0xFF1F2937)
    val faded = content.copy(alpha = 0.7f)

    Box(Modifier.fillMaxWidth().padding(top = if (first) 8.dp else 2.dp, bottom = 2.dp, start = 10.dp, end = 10.dp),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.widthIn(max = maxWidth).drawBehind {
            if (first) {
                val w = 9.dp.toPx(); val h = 11.dp.toPx(); val c = 2.dp.toPx()
                val tail = Path()
                if (mine) {
                    tail.moveTo(size.width - 2.dp.toPx(), 0f)
                    tail.lineTo(size.width + w, 0f)
                    tail.quadraticBezierTo(size.width + c, c, size.width - 2.dp.toPx(), h)
                } else {
                    tail.moveTo(2.dp.toPx(), 0f)
                    tail.lineTo(-w, 0f)
                    tail.quadraticBezierTo(-c, c, 2.dp.toPx(), h)
                }
                tail.close()
                if (mine) drawPath(tail, blue) else drawPath(tail, Color.White)
            }
        }) {
            Column(
                Modifier
                    .then(if (quote != null && !msg.deleted) Modifier.width(IntrinsicSize.Max) else Modifier)
                    .clip(shape)
                    .then(if (mine) Modifier.background(blue) else Modifier.background(Color.White))
                    .combinedClickable(enabled = !msg.deleted, onClick = {}, onLongClick = { menu = true })
                    .padding(
                        if (!msg.deleted && isImage(msg.text)) PaddingValues(3.dp)
                        else PaddingValues(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 7.dp)
                    )
            ) {
                if (quote != null && !msg.deleted) {
                    // kutipan ala WhatsApp: garis aksen di kiri, selebar gelembung
                    val accent = if (mine) Color(0xFFBFE3FF) else Color(0xFF0072FF)
                    Row(
                        Modifier.then(if (isImage(msg.text)) Modifier.padding(3.dp) else Modifier)
                            .padding(bottom = 4.dp).fillMaxWidth().height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(6.dp)).background(content.copy(alpha = 0.12f))
                    ) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(quote.first, color = accent, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(quote.second, color = faded, fontSize = 13.sp, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                val voice = !msg.deleted && isVoice(msg.text)
                if (voice) {
                    VoiceBubble(msg.text, mine, content, if (mine) null else partner, uploadProgress) {
                        MessageMeta(msg, mine, status, faded)
                    }
                } else if (!msg.deleted && isImage(msg.text)) {
                    ImageBubble(msg.text, mine, uploadProgress, onLongClick = { menu = true }) {
                        MessageMeta(msg, mine, status, Color.White.copy(alpha = 0.92f))
                    }
                } else {
                    // jam dan centang menempel di ujung baris terakhir, seperti WhatsApp
                    val body = if (msg.deleted) "Pesan telah dihapus" else msg.text
                    val metaWidth = if (mine && !msg.deleted) 66.dp else 42.dp
                    val text = buildAnnotatedString {
                        if (highlight.isNotEmpty() && !msg.deleted) appendHighlighted(body, highlight, isCurrent) else append(body)
                        append(" ")
                        appendInlineContent("meta", "[ ]")
                    }
                    Box {
                        Text(
                            text, color = if (msg.deleted) faded else content,
                            fontSize = 17.sp, lineHeight = 23.sp,
                            inlineContent = mapOf("meta" to InlineTextContent(
                                Placeholder(with(LocalDensity.current) { metaWidth.toSp() }, 12.sp,
                                    PlaceholderVerticalAlign.TextBottom)
                            ) {})
                        )
                        Box(Modifier.align(Alignment.BottomEnd)) { MessageMeta(msg, mine, status, faded) }
                    }
                }
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Balas") }, onClick = { menu = false; onReply() })
                if (mine) DropdownMenuItem(
                    text = { Text("Hapus untuk semua orang") },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun MessageMeta(msg: Message, mine: Boolean, status: Int, faded: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(format(msg.time, "HH:mm"), color = faded, fontSize = 12.sp, lineHeight = 14.sp)
        if (mine && !msg.deleted) {
            // -1 = menunggu koneksi (loading), 0 = terkirim (1), 1 = sampai (2), 2 = dibaca (2 biru muda)
            val tint = if (status == 2) Color(0xFF7DF9FF) else faded
            Box(Modifier.padding(start = 3.dp).width(19.dp)) {
                if (status < 0) CircularProgressIndicator(
                    Modifier.padding(start = 2.dp).size(11.dp), color = faded, strokeWidth = 1.5.dp
                ) else Icon(Fa.Check, null, Modifier.size(13.dp), tint)
                if (status > 0) Icon(Fa.Check, null, Modifier.padding(start = 5.dp).size(13.dp), tint)
            }
        }
    }
}
