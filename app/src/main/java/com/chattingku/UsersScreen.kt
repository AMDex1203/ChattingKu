@file:OptIn(ExperimentalMaterial3Api::class)

package com.chattingku

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.border
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.firestore.SetOptions
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private var lastTab by mutableStateOf(0)
private val gradient = Brush.linearGradient(
    listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF))
)
private val pageColor = Color(0xFFF3F6FC)
private val muted = Color(0xFF6B7280)
const val DEFAULT_ABOUT = "Hai, saya pakai ChattingKu"
private val tabs = listOf("Beranda", "Tambah", "Status", "Profil")

private fun format(date: Date, pattern: String) =
    SimpleDateFormat(pattern, Locale("id", "ID")).format(date)

private fun DocumentSnapshot.time(field: String) =
    getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()

@Composable
fun UsersScreen(me: String, onOpen: (User) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    // isi terakhir dipakai dulu, agar Beranda tidak kosong saat kembali dari chat
    val cache = remember(me) { HomeCache.of(me) }
    var users by remember { mutableStateOf(cache.users) }
    // waktu pesan terakhir tiap chat; dihitung ulang setiap ada pesan baru tersimpan
    val homeContext = androidx.compose.ui.platform.LocalContext.current
    var lastTimes by remember { mutableStateOf(cache.lastTimes) }
    LaunchedEffect(ChatRepository.version) {
        lastTimes = ChatRepository.lastTimes(homeContext)
        cache.lastTimes = lastTimes
    }
    var friendSince by remember { mutableStateOf(cache.friendSince) }
    var error by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var requestIds by remember { mutableStateOf(cache.requestIds) }
    var myUsername by remember { mutableStateOf(cache.myUsername) }
    // Pemilik listener Beranda adalah UsersScreen secara utuh, bukan satu tab. Panel dibuka sekali
    // selama UsersScreen tampil, dan pindah tab hanya dicatat sebagai aksi.
    DebugPanel("BERANDA", "layar utama (tab Beranda, Tambah, Status, Profil)")
    LaunchedEffect(lastTab) { DebugLog.aksi("Pindah tab ke ${tabs[lastTab]}") }
    // Dari Tambah, Status, atau Profil, tombol kembali menuju Beranda dulu. Di Beranda, kembali keluar dari aplikasi.
    BackHandler(lastTab != 0) { lastTab = 0 }
    var query by remember(lastTab) { mutableStateOf("") }
    var searching by remember(lastTab) { mutableStateOf(false) }

    // listener Beranda dicabut saat aplikasi ke latar dan dipasang lagi saat tampil
    OnlyWhenStarted(me) {
        // hanya profil sendiri yang dipantau
        val a = db.collection("users").document(me).listenL("Beranda/profil-sendiri") { snap, _ ->
            if (snap != null && snap.exists()) {
                users = (users.filter { it.id != me } + snap.toUser()).sortedBy { it.name.lowercase() }
                myUsername = snap.getString("username") ?: ""
            }
        }
        val c = db.collection("users").document(me).collection("requests")
            .listenL("Beranda/permintaan-masuk") { snap, _ ->
                if (snap != null) requestIds = snap.documents.map { it.id }.toSet()
            }
        val b = db.collection("users").document(me).collection("friends")
            .listenL("Beranda/daftar-teman") { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Gagal memuat"
                if (snap != null) friendSince = snap.documents.associate { it.id to it.time("since") }
            }
        listOf(a, b, c)
    }

    // Beranda hanya memuat profil teman dan pengirim permintaan yang belum ada, sekali per id.
    // Tidak ikut berubah saat recompose atau muat ulang.
    LaunchedEffect(friendSince.keys, requestIds) {
        val known = users.map { it.id }.toSet()
        val missing = (friendSince.keys + requestIds).filter { it !in known && it !in cache.asked }
        if (missing.isEmpty()) return@LaunchedEffect
        cache.asked += missing
        missing.chunked(10).forEach { chunk ->
            db.collection("users").whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk)
                .getL("Beranda/muat-profil-teman")
                .addOnSuccessListener { snap -> users = mergeUsers(users, snap.documents.map { it.toUser() }) }
                .addOnFailureListener {
                    cache.asked -= chunk.toSet()
                    error = it.localizedMessage ?: "Gagal memuat"
                }
        }
    }

    // Daftar semua pengguna hanya dimuat saat tab Tambah dibuka, dan paling cepat tiap 10 menit
    LaunchedEffect(lastTab) {
        if (lastTab != 1 || cache.loadingAll) return@LaunchedEffect
        if (cache.allLoadedAt != 0L && System.currentTimeMillis() - cache.allLoadedAt < 10 * 60_000) return@LaunchedEffect
        cache.loadingAll = true
        db.collection("users").getL("Tambah/muat-semua-user")
            .addOnSuccessListener { snap ->
                users = mergeUsers(users, snap.documents.map { it.toUser() })
                cache.allLoadedAt = System.currentTimeMillis()
                cache.loadingAll = false
            }
            .addOnFailureListener {
                cache.loadingAll = false
                error = it.localizedMessage ?: "Gagal memuat"
            }
    }

    val myself = users.firstOrNull { it.id == me } ?: User(me, "")
    SideEffect {
        cache.users = users
        cache.friendSince = friendSince
        cache.requestIds = requestIds
        cache.myUsername = myUsername
    }
    val friends = users.filter { it.id in friendSince }
    fun matches(u: User) = u.name.contains(query.trim(), ignoreCase = true)

    val users2 = db.collection("users")
    fun fail(e: Exception) { error = e.localizedMessage ?: "Gagal" }

    fun sendRequest(id: String) {
        users2.document(id).collection("requests").document(me)
            .setL(mapOf("since" to FieldValue.serverTimestamp()), "Pertemanan/kirim-permintaan")
            .addOnFailureListener(::fail)
    }

    fun accept(id: String) {
        val data = mapOf("since" to FieldValue.serverTimestamp())
        db.batch()
            .set(users2.document(me).collection("friends").document(id), data)
            .set(users2.document(id).collection("friends").document(me), data)
            .delete(users2.document(me).collection("requests").document(id))
            .delete(users2.document(id).collection("requests").document(me))
            .commitL("Pertemanan/terima", 2, 2)
            .addOnFailureListener(::fail)
    }

    fun reject(id: String) {
        users2.document(me).collection("requests").document(id).deleteL("Pertemanan/tolak").addOnFailureListener(::fail)
    }

    // saat panel teman meluncur dari kanan, layar utama ikut bergeser sedikit ke kiri
    Box(Modifier.fillMaxSize().graphicsLayer {
        translationX = -FriendPanel.progress * size.width * 0.22f
        alpha = 1f - 0.15f * FriendPanel.progress
    }) {
    Scaffold(
        modifier = Modifier.wallpaper(),
        containerColor = Color.Transparent,
        bottomBar = { FooterBar(myself, requestIds.size) }
    ) { pad ->
        // isi layar diteruskan sampai ke belakang footer; tiap daftar memberi ruang di ujung bawahnya
        androidx.compose.runtime.CompositionLocalProvider(LocalFooterSpace provides pad.calculateBottomPadding()) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
        Column(Modifier.fillMaxSize()) {
            var picked by remember { mutableStateOf<User?>(null) }
            val context = androidx.compose.ui.platform.LocalContext.current
            val chatOf = { id: String -> listOf(me, id).sorted().joinToString("_") }
            val marked = picked
            if (lastTab == 0 && marked != null) SelectionBar(me, marked) { picked = null }
            else if (lastTab != 3) Row(
                Modifier.fillMaxWidth().background(gradient).statusBarsPadding()
                    .height(60.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (searching) TextField(
                    query, { query = it }, Modifier.weight(1f),
                    placeholder = { Text(if (lastTab == 0) "Cari chat" else "Cari nama teman") },
                    singleLine = true, shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                    )
                ) else Text(
                    if (lastTab == 0) "ChattingKu" else tabs[lastTab],
                    Modifier.weight(1f), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold
                )
                if (lastTab == 0) IconButton({ searching = !searching; query = "" }) {
                    Icon(if (searching) Fa.Close else Fa.Search,
                        "Cari", tint = Color.White)
                }
                Box(Modifier.padding(horizontal = 6.dp).clip(CircleShape).background(Color.White)
                    .clickable { lastTab = 3 }.padding(1.5.dp)) { Avatar(myself, 34) }
            }
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            // geser layar ke kiri/kanan untuk pindah menu; footer ikut menyala
            val pager = rememberPagerState(initialPage = lastTab) { tabs.size }
            LaunchedEffect(pager) { snapshotFlow { pager.targetPage }.collect { lastTab = it } }
            LaunchedEffect(lastTab) {
                if (pager.targetPage != lastTab) pager.animateScrollToPage(lastTab)
            }
            HorizontalPager(
                pager, Modifier.weight(1f).fillMaxWidth(), key = { it }
            ) { tab ->
                Column(Modifier.fillMaxSize().graphicsLayer {
                    // dihitung di tahap gambar agar tidak merekomposisi tiap frame
                    val gap = (pager.currentPage - tab) + pager.currentPageOffsetFraction
                    val away = (if (gap < 0) -gap else gap).coerceIn(0f, 1f)
                    alpha = 1f - 0.4f * away
                    scaleX = 1f - 0.05f * away
                    scaleY = 1f - 0.05f * away
                }) {
                    when (tab) {
                        0 -> PeopleList("Pesan", friends.filter(::matches)
                            // yang disematkan tetap paling atas, sisanya urut dari pesan terbaru
                            .sortedWith(
                                compareByDescending<User> { ChatPrefs.pinned(context, chatOf(it.id)) }
                                    .thenByDescending { u ->
                                        val chat = chatOf(u.id)
                                        lastTimes[chat]?.takeIf { it > ChatPrefs.cleared(context, chat) } ?: 0L
                                    }
                            ), "Belum ada chat. Tambah teman dulu.", {
                    Column {
                        UpdateRow()
                        Text("Pesan", Modifier.padding(16.dp, 8.dp), fontWeight = FontWeight.Bold)
                    }
                }) { u ->
                            val info = chatInfo(me, u.id)
                    // chat yang dihapus muncul lagi hanya bila ada pesan baru
                    if (!(ChatPrefs.hidden(context, chatOf(u.id)) && info.date == null))
                    PersonCard(u, info.text, { selectedId = u.id },
                        { if (picked == null) { onOpen(u) } else { picked = if (picked?.id == u.id) null else u } },
                        onLongClick = { picked = u }, selected = picked?.id == u.id, live = true,
                        lead = { if (info.mine) SentTicks(info.status) }) {
                        Column(horizontalAlignment = Alignment.End) {
                            info.date?.let {
                                val today = format(it, "ddMMyy") == format(Date(), "ddMMyy")
                                Text(format(it, if (today) "HH:mm" else "dd/MM"), color = muted, fontSize = 12.sp)
                            }
                            if (ChatPrefs.pinned(context, chatOf(u.id))) PinIcon(muted, 16.dp)
                            if (info.unread > 0) Badge(containerColor = Color(0xFFE53935), contentColor = Color.White) {
                                Text(if (info.unread >= 50) "50+" else "${info.unread}")
                            }
                        }
                    }
                }
                1 -> AddFriend(
                    me, myUsername, users, friendSince.keys, requestIds,
                    onDetail = { selectedId = it }, onSend = ::sendRequest,
                    onAccept = ::accept, onReject = ::reject
                )
                2 -> StatusPage(myself, friends, onOpen)
                        else -> Profile(myself, myUsername)
                    }
                }
            }
        }
        if (lastTab == 0) FriendButton(friends, onOpen) { selectedId = it }
        val selected = users.firstOrNull { it.id == selectedId }
        if (selected != null) DetailPage(selected, friendSince[selected.id], selected.id in friendSince,
            onClose = { selectedId = null },
            onAction = { u ->
                if (u.id in friendSince) {
                    selectedId = null
                    onOpen(u)
                } else if (u.id in requestIds) accept(u.id)
                else sendRequest(u.id)
            })
        }
        }
    }
    }
}

// Detail profil sebagai halaman penuh yang masuk dari kanan (bukan modal)
@Composable
private fun DetailPage(
    user: User, since: Date?, isFriend: Boolean, onClose: () -> Unit, onAction: (User) -> Unit
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    fun close() {
        scope.launch {
            progress.animateTo(0f, tween(300, easing = FastOutLinearInEasing))
            onClose()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialog()
        BackHandler { close() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            progress.animateTo(1f, tween(350, easing = LinearOutSlowInEasing))
        }
        Column(
            Modifier.fillMaxSize().graphicsLayer { translationX = (1f - progress.value) * size.width }
                .background(Color.White)
        ) {
            Row(
                Modifier.fillMaxWidth().background(gradient).padding(top = top).height(60.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton({ close() }) {
                    Icon(Fa.ArrowBack, "Kembali", tint = Color.White)
                }
                Text("Info profil", Modifier.padding(start = 6.dp), color = Color.White,
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            val me = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""
            val chat = listOf(me, user.id).sorted().joinToString("_")
            val blocked = ChatBlocks.isBlocked(context, chat)
            var confirmBlock by remember { mutableStateOf(false) }
            var reporting by remember { mutableStateOf(false) }
            val danger = Color(0xFFD93025)
            fun toast(text: String) =
                android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()

            // gaya WhatsApp: bagian putih selebar layar, dipisah jeda abu-abu
            Column(
                Modifier.weight(1f).fillMaxWidth().background(Color(0xFFF1F2F4))
                    .verticalScroll(rememberScrollState()).padding(bottom = bottom + 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().background(Color.White).padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Avatar(user, 128)
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(user.name, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        VerifiedBadge(user.id)
                    }
                    Spacer(Modifier.height(18.dp))
                    OutlinedButton({ onAction(user) }, shape = RoundedCornerShape(12.dp)) {
                        Icon(if (isFriend) Fa.Send else Fa.Add, null,
                            Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isFriend) "Kirim Pesan" else "Tambah Teman")
                    }
                }
                Column(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 20.dp)) {
                    Column(Modifier.padding(vertical = 16.dp)) {
                        Text(user.about.ifBlank { DEFAULT_ABOUT }, fontSize = 16.sp)
                        Text("About", color = muted, fontSize = 13.sp)
                    }
                    HorizontalDivider(color = Color(0xFFE9EAEC))
                    Column(Modifier.padding(vertical = 16.dp)) {
                        Text(if (!isFriend) "Belum berteman"
                            else since?.let { format(it, "d MMMM yyyy") } ?: "Teman", fontSize = 16.sp)
                        Text(if (isFriend) "Berteman sejak" else "Status pertemanan",
                            color = muted, fontSize = 13.sp)
                    }
                }
                Column(Modifier.fillMaxWidth().background(Color.White)) {
                    @Composable
                    fun DangerRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, click: () -> Unit) {
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = click).padding(20.dp, 17.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, Modifier.size(22.dp), tint = danger)
                            Spacer(Modifier.width(20.dp))
                            Text(label, color = danger, fontSize = 16.sp)
                        }
                    }
                    DangerRow(Fa.Lock, (if (blocked) "Buka blokir " else "Blokir ") + user.name) {
                        if (blocked) ChatBlocks.unblock(context, chat) else confirmBlock = true
                    }
                    DangerRow(Fa.Warning, "Laporkan " + user.name) { reporting = true }
                }
            }

            if (confirmBlock) AlertDialog(
                onDismissRequest = { confirmBlock = false },
                title = { Text("Blokir ${user.name}?") },
                text = { Text("Anda tidak akan menerima pesan atau notifikasi dari kontak ini. " +
                    "Kontak ini akan melihat bahwa Anda tidak menerima pesan darinya.") },
                confirmButton = {
                    TextButton({ ChatBlocks.block(context, chat, user.id); confirmBlock = false }) {
                        Text("Blokir", color = danger)
                    }
                },
                dismissButton = { TextButton({ confirmBlock = false }) { Text("Batal") } }
            )
            if (reporting) AlertDialog(
                onDismissRequest = { reporting = false },
                title = { Text("Laporkan ${user.name}") },
                text = {
                    Column {
                        listOf("Spam", "Konten tidak pantas", "Pelecehan", "Penipuan", "Akun palsu").forEach { reason ->
                            TextButton({
                                reporting = false
                                FirebaseFirestore.getInstance().collection("reports").addL(mapOf(
                                    "from" to me, "about" to user.id, "reason" to reason,
                                    "time" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                ), "Profil/laporkan-akun")
                                    .addOnSuccessListener { toast("Laporan terkirim") }
                                    .addOnFailureListener { toast("Gagal melapor") }
                            }) { Text(reason) }
                        }
                    }
                },
                confirmButton = { TextButton({ reporting = false }) { Text("Batal") } }
            )
        }
    }
}

// tinggi footer menu, dipakai sebagai ruang kosong di ujung bawah daftar
val LocalFooterSpace = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
private fun PeopleList(
    title: String, list: List<User>, empty: String,
    header: @Composable () -> Unit = {}, row: @Composable (User) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalFooterSpace.current)) {
        item { header() }
        if (list.isEmpty()) item { Text(empty, Modifier.padding(16.dp), color = muted) }
        items(list, key = { it.id }) { row(it) }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PersonCard(
    user: User, subtitle: String, onAvatar: () -> Unit, onClick: () -> Unit,
    lead: @Composable () -> Unit = {}, onLongClick: (() -> Unit)? = null,
    selected: Boolean = false, live: Boolean = false, trailing: @Composable () -> Unit = {}
) {
    // di daftar chat, status online teman dipantau langsung agar sama dengan di PM
    @Suppress("NAME_SHADOWING")
    val user = rememberLiveUser(user, live)
    val now = rememberNow()
    val online = isOnline(user, now)
    // ketuk foto: pratinjau tumbuh dari foto itu (aksi: kirim pesan atau lihat info)
    var avatarBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var preview by remember { mutableStateOf(false) }
    if (preview) avatarBounds?.let {
        AvatarPreview(user, it, onMessage = onClick, onInfo = onAvatar) { preview = false }
    }
    Column {
        Row(
            Modifier.fillMaxWidth()
                .background(if (selected) Color(0x330072FF) else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(16.dp, 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(
                    Modifier.clip(CircleShape)
                        .onGloballyPositioned { avatarBounds = it.boundsInWindow() }
                        .clickable { preview = true }
                ) { Avatar(user, 50) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                Text(user.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                    VerifiedBadge(user.id)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    lead()
                    Text(subtitle, color = muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            trailing()
        }
        HorizontalDivider(Modifier.padding(start = 80.dp), color = Color(0xFFEDEFF3))
    }
}

private data class ChatInfo(
    val text: String, val date: Date?, val unread: Int,
    val mine: Boolean = false, val status: Int = 0
)

// -1 = menunggu koneksi (loading), 0 = terkirim (1 centang), 1 = sampai (2 centang), 2 = dibaca (2 centang biru)
@Composable
private fun SentTicks(status: Int) {
    val tint = if (status == 2) Color(0xFF1D9BF0) else muted
    Box(Modifier.padding(end = 4.dp).width(20.dp)) {
        if (status < 0) CircularProgressIndicator(
            Modifier.padding(start = 2.dp).size(11.dp), color = muted, strokeWidth = 1.5.dp
        ) else Icon(Fa.Check, null, Modifier.size(14.dp), tint)
        if (status > 0) Icon(Fa.Check, null, Modifier.padding(start = 5.dp).size(14.dp), tint)
    }
}

// Memantau profil satu teman secara langsung (online/offline dan terakhir online)
@Composable
private fun rememberLiveUser(user: User, enabled: Boolean): User {
    var fresh by remember(user.id) { mutableStateOf<User?>(null) }
    // baris yang hanya lewat sekilas (pindah tab, scroll cepat) tidak sempat membuka listener
    var armed by remember(user.id) { mutableStateOf(false) }
    LaunchedEffect(user.id, enabled) {
        armed = false
        if (enabled) {
            kotlinx.coroutines.delay(1500)
            armed = true
        }
    }
    OnlyWhenStarted(user.id, enabled && armed) {
        if (!(enabled && armed)) emptyList()
        else listOf(
            FirebaseFirestore.getInstance().collection("users").document(user.id)
                .listenL("Beranda/profil-teman-live") { snap, _ -> if (snap != null && snap.exists()) fresh = snap.toUser() }
        )
    }
    val f = fresh ?: return user
    // pakai data yang paling baru antara daftar dan pantauan langsung
    return if (maxOf(f.lastSeen, f.lastOnline) >= maxOf(user.lastSeen, user.lastOnline)) f else user
}

@Composable
private fun chatInfo(me: String, other: String): ChatInfo {
    val chatId = listOf(me, other).sorted().joinToString("_")
    val docs = rememberMessages(chatId, PAGE, live = false)
    val context = androidx.compose.ui.platform.LocalContext.current
    ReceiptCache.init(context)
    val states = FirebaseFirestore.getInstance().collection("chats").document(chatId).collection("state")
    val newest = docs.firstOrNull()

    // status sampai/dibaca dari teman; dibaca langsung dari ReceiptCache agar ikut berubah saat PM memperbarui
    val otherDelivered = ReceiptCache.delivered(chatId)
    val otherRead = ReceiptCache.read(chatId)
    // tanda dibaca milik sendiri disimpan di HP ini (0 = belum diketahui)
    val readAt = ReceiptCache.myRead(chatId)

    val last = newest
    val text = when {
        last == null -> "Mulai chat"
        last.deleted -> "Pesan dihapus"
        else -> voiceLabel(last.text)
    }
    val unread = if (readAt == 0L) 0 else docs.count { it.senderId == other && !it.deleted && it.time.time > readAt }
    val lastTime = last?.time?.time ?: 0L
    val mine = last != null && last.senderId == me && !last.deleted
    val status = when {
        last != null && last.id in ChatRepository.unsent -> -1
        lastTime <= otherRead -> 2
        lastTime <= otherDelivered -> 1
        else -> 0
    }

    // Pantau status teman hanya bila pesan terakhir milik kita dan belum dibaca.
    // Setelah dibaca (centang biru) tidak ada listener lagi untuk chat ini.
    val needListener = mine && status < 2
    OnlyWhenStarted(chatId, needListener) {
        if (!needListener) emptyList()
        else listOf(
            states.document(other).listenL("Beranda/status-baca-teman") { snap, _ ->
                if (snap != null) ReceiptCache.update(
                    chatId, snap.time("deliveredAt")?.time ?: 0L, snap.time("readAt")?.time ?: 0L
                )
            }
        )
    }

    // 1 teman = 1x baca, dan hanya bila HP ini belum punya catatan baca untuk chat ini
    LaunchedEffect(chatId) {
        if (ReceiptCache.myRead(chatId) == 0L && ReceiptCache.askOwnReadOnce(chatId)) {
            states.document(me).getL("Beranda/baca-status-sendiri")
                .addOnSuccessListener { ReceiptCache.restoreMyRead(chatId, it.time("readAt")?.time ?: 0L) }
        }
    }

    // tandai "sampai" hanya bila ada pesan masuk yang benar-benar baru
    LaunchedEffect(other, newest?.id) {
        val marks = context.getSharedPreferences("delivered", android.content.Context.MODE_PRIVATE)
        if (newest != null && newest.senderId == other && newest.time.time > marks.getLong(chatId, 0L)) {
            states.document(me).setL(
                mapOf("deliveredAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()),
                "Beranda/tandai-sampai", SetOptions.merge()
            )
            marks.edit().putLong(chatId, newest.time.time).apply()
        }
    }
    return ChatInfo(text, last?.time, unread, mine, status)
}

@Composable
private fun Profile(user: User, username: String) {
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var subscription by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf(false) }
    val doc = FirebaseFirestore.getInstance().collection("users").document(user.id)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val photo = encodePhoto(context, uri)
            if (photo == null) status = "Foto tidak bisa dibaca"
            else doc.setL(mapOf("photo" to photo), "Profil/ganti-foto", SetOptions.merge())
                .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
        }
    }
    val email = FirebaseAuth.getInstance().currentUser?.email ?: ""
    val local = email.substringBefore('@')
    val masked = local.take((local.length - 1).coerceIn(1, 5)) + "***@" + email.substringAfter('@')

    fun share() {
        val link = "https://github.com/${BuildConfig.REPO}/releases/latest"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Yuk chat di ChattingKu: $link")
        context.startActivity(Intent.createChooser(send, "Bagikan ChattingKu"))
    }

    fun notificationSettings() {
        context.startActivity(
            if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalFooterSpace.current)) {
        Box(Modifier.fillMaxWidth()) {
            // spanduk bermotif
            Canvas(Modifier.fillMaxWidth().height(180.dp).background(gradient)) {
                val step = 48.dp.toPx()
                for (row in 0..(size.height / step).toInt()) {
                    for (col in 0..(size.width / step).toInt()) {
                        val center = Offset(col * step + if (row % 2 == 0) 0f else step / 2, row * step)
                        if ((row + col) % 2 == 0) drawCircle(Color.White.copy(alpha = 0.14f), 10.dp.toPx(),
                            center, style = Stroke(1.5.dp.toPx()))
                        else drawCircle(Color.White.copy(alpha = 0.18f), 3.dp.toPx(), center)
                    }
                }
            }
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                IconButton(::share) { Icon(Fa.Share, "Bagikan", tint = Color.White) }
                IconButton({ editing = true }) { Icon(Fa.Edit, "Edit", tint = Color.White) }
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    user.about.ifBlank { "Tulis About..." },
                    Modifier.padding(horizontal = 48.dp).clip(RoundedCornerShape(20.dp))
                        .background(Color.White).clickable { editing = true }.padding(18.dp, 10.dp),
                    color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Box(Modifier.clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Box(Modifier.clip(CircleShape).background(Color.White).padding(4.dp)) { Avatar(user, 128) }
                    Icon(Fa.Add, "Ganti foto",
                        Modifier.align(Alignment.BottomEnd).size(36.dp).clip(CircleShape)
                            .background(Color(0xFF0072FF)).padding(6.dp), tint = Color.White)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                Text(user.name, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    VerifiedBadge(user.id)
                }
                if (username.isNotEmpty()) Text("@$username", color = Color(0xFF0072FF))
                Text(masked, color = muted)
                if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.height(16.dp))
        MenuRow(Fa.Person, "Akun", "Password, keamanan, dan keluar") { account = true }
        MenuRow(Fa.Lock, "Privasi", "Siapa yang bisa melihat data Anda") { privacy = true }
        MenuRow(Fa.Notifications, "Notifikasi", "Suara dan izin notifikasi") { notificationSettings() }
        MenuRow(Fa.Star, "Subscription", "Buka fitur ChattingKu yang lebih lengkap") { subscription = true }
        MenuRow(Fa.Share, "Undang teman", "Bagikan link unduhan ChattingKu") { share() }
        MenuRow(Fa.Info, "Tentang aplikasi", "ChattingKu versi ${BuildConfig.VERSION_NAME}") {}
    }

    // panel Akun (password dan keluar), masuk dari kanan seperti Daftar Teman
    AccountPanel(account, { account = false }, masked) {
        lastTab = 0
        FirebaseAuth.getInstance().signOut()
    }

    if (editing) {
        var name by remember { mutableStateOf(user.name) }
        var about by remember { mutableStateOf(user.about) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit profil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nama") }, singleLine = true)
                    OutlinedTextField(about, { about = it.take(140) }, label = { Text("About") }, maxLines = 3)
                }
            },
            confirmButton = {
                Button({
                    doc.setL(mapOf("name" to name.trim(), "about" to about.trim()), "Profil/ubah-nama-about", SetOptions.merge())
                        .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
                    editing = false
                }, enabled = name.isNotBlank()) { Text("Simpan") }
            },
            dismissButton = { TextButton({ editing = false }) { Text("Batal") } }
        )
    }
    if (subscription) AlertDialog(
        onDismissRequest = { subscription = false },
        title = { Text("Subscription") },
        text = { Text("Paket berlangganan untuk fitur ChattingKu yang lebih lengkap akan segera hadir.") },
        confirmButton = { TextButton({ subscription = false }) { Text("Mengerti") } }
    )
    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text("Privasi") },
        text = { Text("Nama, foto, About, dan status online Anda terlihat oleh semua pengguna ChattingKu. Email tidak ditampilkan ke pengguna lain.") },
        confirmButton = { TextButton({ privacy = false }) { Text("Mengerti") } }
    )
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(24.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = muted)
        Column(Modifier.padding(start = 28.dp)) {
            Text(title, fontSize = 17.sp)
            Text(subtitle, color = muted, fontSize = 14.sp)
        }
    }
}

private fun Modifier.wallpaper() = this
    .background(Brush.verticalGradient(listOf(Color(0xFFE6F4FF), Color(0xFFF4EEFF))))
    .drawBehind {
        val step = 64.dp.toPx()
        for (row in 0..(size.height / step).toInt()) {
            for (col in 0..(size.width / step).toInt()) {
                val center = Offset(col * step + if (row % 2 == 0) step / 4 else step * 3 / 4, row * step + step / 2)
                val tint = Color(0xFF0072FF).copy(alpha = 0.07f)
                if ((row + col) % 2 == 0) drawCircle(tint, 9.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                else drawCircle(tint, 4.dp.toPx(), center)
            }
        }
    }

@Composable
private fun AddFriend(
    me: String, myUsername: String, users: List<User>, friendIds: Set<String>, requestIds: Set<String>,
    onDetail: (String) -> Unit, onSend: (String) -> Unit,
    onAccept: (String) -> Unit, onReject: (String) -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    var input by remember { mutableStateOf("") }
    var foundId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }

    DisposableEffect(foundId) {
        sent = false
        val reg = foundId?.let { id ->
            db.collection("users").document(id).collection("requests").document(me)
                .listenL("Tambah/cek-permintaan-terkirim") { snap, _ -> sent = snap?.exists() == true }
        }
        onDispose { reg?.remove() }
    }

    fun search() {
        val name = input.trim().removePrefix("@").lowercase()
        foundId = null
        if (!name.matches(Regex("^[a-z0-9_.]{3,20}$"))) {
            message = "Masukkan username yang lengkap"
            return
        }
        message = "Mencari..."
        db.collection("usernames").document(name).getL("Tambah/cari-username")
            .addOnSuccessListener {
                val id = it.getString("uid")
                foundId = id?.takeIf { found -> found != me }
                message = when (id) {
                    null -> "Username tidak ditemukan"
                    me -> "Itu username Anda sendiri"
                    else -> ""
                }
            }
            .addOnFailureListener { message = it.localizedMessage ?: "Gagal mencari" }
    }

    val requests = users.filter { it.id in requestIds }
    val context = LocalContext.current
    val brand = Color(0xFF0072FF)
    val panel = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
    fun toast(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()

    // orang yang belum berteman; yang sudah mengirim permintaan tampil di bagian permintaan
    val others = users.filter { it.id != me && it.id !in friendIds && it.id !in requestIds }
    var showAll by remember { mutableStateOf(false) }
    val suggested = others.take(minOf(6, (others.size + 1) / 2))
    val explore = if (showAll) others else others.drop(suggested.size).take(6)

    // permintaan yang sudah saya kirim, dicek sekali untuk tiap kartu yang tampil
    val sentTo = remember { mutableStateMapOf<String, Boolean>() }
    @Composable
    fun AddButton(u: User, outlined: Boolean) {
        LaunchedEffect(u.id) {
            if (u.id !in sentTo) db.collection("users").document(u.id).collection("requests").document(me)
                .getL("Tambah/cek-kartu").addOnSuccessListener { sentTo[u.id] = it.exists() }
        }
        val waiting = sentTo[u.id] == true
        val shape = Modifier.fillMaxWidth().height(36.dp).clip(CircleShape)
        Row(
            (if (waiting) shape.background(Color(0xFFEEF0F4))
            else if (outlined) shape.border(1.dp, brand, CircleShape)
            else shape.background(gradient))
                .clickable(enabled = !waiting) { sentTo[u.id] = true; onSend(u.id) },
            Arrangement.Center, Alignment.CenterVertically
        ) {
            val color = if (waiting) muted else if (outlined) brand else Color.White
            if (!waiting) Icon(Fa.AddPerson, null, Modifier.size(16.dp), color)
            Text(if (waiting) "Menunggu" else "Tambah Teman", Modifier.padding(start = 5.dp),
                color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp,
            bottom = 24.dp + LocalFooterSpace.current),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. pencarian: aksi utama halaman ini
        item {
            Row(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color.White)
                    .padding(start = 16.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Fa.Search, null, tint = muted)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (input.isEmpty()) Text("Cari username teman", color = muted.copy(alpha = 0.8f), fontSize = 16.sp)
                    androidx.compose.foundation.text.BasicTextField(
                        input, { input = it.take(21) }, Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontSize = 16.sp, color = Color(0xFF1F2937)),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(brand),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() })
                    )
                }
                Box(
                    Modifier.height(44.dp).clip(CircleShape).background(gradient).clickable(onClick = ::search)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Cari", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(start = 20.dp, top = 8.dp), color = muted, fontSize = 13.sp)
        }
        // hasil pencarian
        users.firstOrNull { it.id == foundId }?.let { u ->
            item {
                Column(panel) {
                    PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { onDetail(u.id) }, { onDetail(u.id) }) {
                        when {
                            u.id in friendIds -> Text("Teman", color = muted)
                            u.id in requestIds -> Button({ onAccept(u.id) }) { Text("Terima") }
                            sent || sentTo[u.id] == true -> Text("Menunggu", color = muted, fontSize = 12.sp)
                            else -> Button({ onSend(u.id) }) { Text("Tambah") }
                        }
                    }
                }
            }
        }
        // permintaan masuk hanya tampil bila ada
        if (requests.isNotEmpty()) item {
            Text("Permintaan pertemanan (${requests.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        items(requests, key = { it.id }) { u ->
            Column(panel.padding(bottom = 12.dp)) {
                PersonCard(u, "Ingin berteman dengan Anda", { onDetail(u.id) }, { onDetail(u.id) })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ onReject(u.id) }, Modifier.weight(1f)) { Text("Tolak") }
                    Button({ onAccept(u.id) }, Modifier.weight(1f)) { Text("Terima") }
                }
            }
        }
        if (suggested.isNotEmpty() && !showAll) {
            item { Text("Mungkin Anda kenal", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            item {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(suggested, key = { it.id }) { u ->
                        Column(
                            Modifier.width(148.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                                .border(1.dp, Color(0xFFE8EBF2), RoundedCornerShape(16.dp))
                                .clickable { onDetail(u.id) }.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Avatar(u, 84)
                            PersonName(u, Modifier.padding(top = 8.dp))
                            Spacer(Modifier.height(8.dp))
                            AddButton(u, outlined = false)
                        }
                    }
                }
            }
        }
        if (explore.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Jelajahi Orang", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (others.size > suggested.size + 6 || showAll) Text(
                        if (showAll) "Ringkas" else "Lihat Semua",
                        Modifier.clickable { showAll = !showAll }.padding(4.dp),
                        color = brand, fontWeight = FontWeight.SemiBold, fontSize = 14.sp
                    )
                }
            }
            items(explore.chunked(2), key = { it.first().id }) { pair ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    pair.forEach { u ->
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White)
                                .border(1.dp, Color(0xFFE8EBF2), RoundedCornerShape(16.dp))
                                .clickable { onDetail(u.id) }
                        ) {
                            CoverPhoto(u)
                            Column(Modifier.padding(10.dp)) {
                                PersonName(u)
                                Spacer(Modifier.height(8.dp))
                                AddButton(u, outlined = true)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        // username sendiri, untuk dibagikan
        item {
            Row(panel.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(gradient), contentAlignment = Alignment.Center) {
                    Text("@", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Username Anda", color = muted, fontSize = 12.sp)
                    Text(
                        if (myUsername.isEmpty()) "Belum dibuat" else "@$myUsername",
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = if (myUsername.isEmpty()) muted else Color(0xFF1F2937)
                    )
                }
                if (myUsername.isNotEmpty()) {
                    OutlinedButton({
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("username", "@$myUsername"))
                        toast("Username disalin")
                    }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Salin") }
                    Spacer(Modifier.width(6.dp))
                    IconButton({
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "Tambahkan saya di ChattingKu: @$myUsername")
                        context.startActivity(Intent.createChooser(send, "Bagikan username"))
                    }) { Icon(Fa.Share, "Bagikan", tint = brand) }
                }
            }
            if (myUsername.isEmpty()) Text(
                "Buat username di menu Profil agar teman bisa mencari Anda.",
                Modifier.padding(start = 20.dp, top = 6.dp), color = muted, fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun PersonName(user: User, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(user.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            VerifiedBadge(user.id)
        }
        Text(if (user.username.isNotEmpty()) "@" + user.username else user.about.ifBlank { DEFAULT_ABOUT },
            color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// foto profil selebar kartu
@Composable
private fun CoverPhoto(user: User) {
    val photo = remember(user.photo) {
        runCatching {
            val bytes = android.util.Base64.decode(user.photo, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.25f).background(gradient), contentAlignment = Alignment.Center) {
        if (photo != null) androidx.compose.foundation.Image(photo, null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Text(user.name.take(1).uppercase(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
    }
}

// Jarak ikon ke teks pada menu bawah; perbesar angkanya bila ingin lebih rapat lagi
private val LABEL_PULL_UP = 5.dp

// Menarik komponen ke atas dan ikut memendekkan tingginya, sehingga kapsul menyusut dan tidak menyisakan ruang kosong
private fun Modifier.pullUp(amount: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val pull = amount.roundToPx()
    layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) { placeable.place(0, -pull) }
}

@Composable
private fun FooterBar(myself: User, pending: Int) {
    val shape = RoundedCornerShape(percent = 50) // sisi kiri dan kanan setengah lingkaran penuh
    // bagian luar kapsul transparan; kapsulnya sendiri agak tembus pandang
    // tepat di atas garis gestur sistem, tidak menimpanya
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Row(
        Modifier.fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = navInset + 2.dp)
            .clip(shape).background(Color.White.copy(alpha = 0.78f))
            .border(1.dp, Color.White, shape).padding(horizontal = 4.dp, vertical = 5.dp)
    ) {
        tabs.forEachIndexed { i, label ->
            val selected = lastTab == i
            val fill by animateFloatAsState(if (selected) 1f else 0f, tween(220), label = "fill")
            val tint by animateColorAsState(if (selected) Color.White else muted, tween(220), label = "tint")
            val lift by animateFloatAsState(
                if (selected) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "icon"
            )
            Column(
                // tanpa ripple/sorotan abu-abu pada tab; penanda aktif hanya lingkaran gradient
                Modifier.weight(1f).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null
                ) { lastTab = i },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // tab aktif: lingkaran gradient di belakang ikon saja
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(gradient, alpha = fill),
                    contentAlignment = Alignment.Center
                ) {
                    BadgedBox(badge = { if (i == 1 && pending > 0) Badge { Text("$pending") } }) {
                        Box(Modifier.scale(lift)) {
                            if (i == 3) Avatar(myself, 22) else NavIcon(i, tint, selected, 22.dp)
                        }
                    }
                }
                Text(
                    label, Modifier.pullUp(LABEL_PULL_UP),
                    color = if (selected) Color(0xFF0072FF) else muted, fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1
                )
            }
        }
    }
}

private fun mergeUsers(old: List<User>, fresh: List<User>): List<User> {
    val ids = fresh.map { it.id }.toSet()
    return (old.filter { it.id !in ids } + fresh).sortedBy { it.name.lowercase() }
}

private class HomeCache {
    val asked = mutableSetOf<String>()
    var allLoadedAt = 0L
    var loadingAll = false
    var users = listOf<User>()
    var lastTimes = mapOf<String, Long>()
    var friendSince = mapOf<String, Date?>()
    var requestIds = setOf<String>()
    var myUsername = ""

    companion object {
        private val all = mutableMapOf<String, HomeCache>()
        fun of(uid: String) = all.getOrPut(uid) { HomeCache() }
    }
}
