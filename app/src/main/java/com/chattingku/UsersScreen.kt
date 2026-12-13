@file:OptIn(ExperimentalMaterial3Api::class)

package com.chattingku

import androidx.compose.material.icons.filled.Star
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Search
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
private const val DEFAULT_ABOUT = "Hai, saya pakai ChattingKu"
private val tabs = listOf(
    Icons.Filled.Home to "Beranda", Icons.Filled.AddCircle to "Tambah",
    Icons.Filled.Star to "Status", Icons.Filled.Person to "Profil"
)

private fun format(date: Date, pattern: String) =
    SimpleDateFormat(pattern, Locale("id", "ID")).format(date)

private fun DocumentSnapshot.time(field: String) =
    getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()

@Composable
fun UsersScreen(me: String, onOpen: (User) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var users by remember { mutableStateOf(listOf<User>()) }
    var friendSince by remember { mutableStateOf(mapOf<String, Date?>()) }
    var error by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var requestIds by remember { mutableStateOf(setOf<String>()) }
    var myUsername by remember { mutableStateOf("") }
    var query by remember(lastTab) { mutableStateOf("") }
    var searching by remember(lastTab) { mutableStateOf(false) }

    DisposableEffect(me) {
        val a = db.collection("users").addSnapshotListener { snap, e ->
            if (e != null) error = e.localizedMessage ?: "Gagal memuat"
            if (snap != null) {
                users = snap.documents.map { it.toUser() }.sortedBy { it.name.lowercase() }
                myUsername = snap.documents.firstOrNull { it.id == me }?.getString("username") ?: ""
            }
        }
        val c = db.collection("users").document(me).collection("requests")
            .addSnapshotListener { snap, _ ->
                if (snap != null) requestIds = snap.documents.map { it.id }.toSet()
            }
        val b = db.collection("users").document(me).collection("friends")
            .addSnapshotListener { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Gagal memuat"
                if (snap != null) friendSince = snap.documents.associate { it.id to it.time("since") }
            }
        onDispose { a.remove(); b.remove(); c.remove() }
    }

    val myself = users.firstOrNull { it.id == me } ?: User(me, "")
    val friends = users.filter { it.id in friendSince }
    fun matches(u: User) = u.name.contains(query.trim(), ignoreCase = true)

    val users2 = db.collection("users")
    fun fail(e: Exception) { error = e.localizedMessage ?: "Gagal" }

    fun sendRequest(id: String) {
        users2.document(id).collection("requests").document(me)
            .set(mapOf("since" to FieldValue.serverTimestamp()))
            .addOnFailureListener(::fail)
    }

    fun accept(id: String) {
        val data = mapOf("since" to FieldValue.serverTimestamp())
        db.batch()
            .set(users2.document(me).collection("friends").document(id), data)
            .set(users2.document(id).collection("friends").document(me), data)
            .delete(users2.document(me).collection("requests").document(id))
            .delete(users2.document(id).collection("requests").document(me))
            .commit()
            .addOnFailureListener(::fail)
    }

    fun reject(id: String) {
        users2.document(me).collection("requests").document(id).delete().addOnFailureListener(::fail)
    }

    Scaffold(
        modifier = Modifier.wallpaper(),
        containerColor = Color.Transparent,
        bottomBar = { FooterBar(myself, requestIds.size) }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()).clipToBounds()) {
        Column(Modifier.fillMaxSize()) {
            if (lastTab != 3) Row(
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
                    if (lastTab == 0) "ChattingKu" else tabs[lastTab].second,
                    Modifier.weight(1f), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold
                )
                if (lastTab == 0) IconButton({ searching = !searching; query = "" }) {
                    Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search,
                        "Cari", tint = Color.White)
                }
                Box(Modifier.padding(horizontal = 6.dp).clip(CircleShape).background(Color.White)
                    .clickable { lastTab = 3 }.padding(1.5.dp)) { Avatar(myself, 34) }
            }
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            AnimatedContent(
                targetState = lastTab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    // layar lama hilang dulu, baru layar baru muncul
                    fadeIn(tween(180, delayMillis = 90)) togetherWith fadeOut(tween(90)) using null
                },
                label = "tab"
            ) { tab ->
                Column(Modifier.fillMaxSize()) {
                    when (tab) {
                        0 -> PeopleList("Pesan", friends.filter(::matches), "Belum ada chat. Tambah teman dulu.", {
                    Column {
                        UpdateRow()
                        if (friends.isNotEmpty()) FriendStrip(friends) { selectedId = it }
                        Text("Pesan", Modifier.padding(16.dp, 8.dp), fontWeight = FontWeight.Bold)
                    }
                }) { u ->
                            val info = chatInfo(me, u.id)
                    PersonCard(u, info.text, { selectedId = u.id }, { onOpen(u) },
                        lead = { if (info.mine) SentTicks(info.status) }) {
                        Column(horizontalAlignment = Alignment.End) {
                            info.date?.let {
                                val today = format(it, "ddMMyy") == format(Date(), "ddMMyy")
                                Text(format(it, if (today) "HH:mm" else "dd/MM"), color = muted, fontSize = 12.sp)
                            }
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
        val selected = users.firstOrNull { it.id == selectedId }
        DetailSheet(selected, selected?.let { friendSince[it.id] }, selected?.id in friendSince,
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

@Composable
private fun BoxScope.DetailSheet(
    user: User?, since: Date?, isFriend: Boolean, onClose: () -> Unit, onAction: (User) -> Unit
) {
    var shown by remember { mutableStateOf(user) }
    if (user != null) shown = user
    BackHandler(user != null, onClose)
    AnimatedVisibility(user != null, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))
            .pointerInput(Unit) { detectTapGestures { onClose() } })
    }
    AnimatedVisibility(
        user != null, Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically { it }, exit = slideOutVertically { it }
    ) {
        shown?.let { u ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Color.White).pointerInput(Unit) { detectTapGestures {} }.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Avatar(u, 96)
                Row(verticalAlignment = Alignment.CenterVertically) {
                Text(u.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    VerifiedBadge(u.id)
                }
                InfoCard("About", u.about.ifBlank { DEFAULT_ABOUT })
                val now = rememberNow()
                InfoCard("Status online", if (isOnline(u, now)) "Online"
                    else lastOnlineText(u, now) ?: "Offline")
                InfoCard("Status pertemanan", if (!isFriend) "Belum berteman"
                    else since?.let { "Berteman sejak " + format(it, "d MMMM yyyy") } ?: "Teman")
                Button({ onAction(u) }, Modifier.fillMaxWidth().height(50.dp)) {
                    Text(if (isFriend) "Kirim Pesan" else "Tambah Teman")
                }
            }
        }
    }
}

@Composable
private fun PeopleList(
    title: String, list: List<User>, empty: String,
    header: @Composable () -> Unit = {}, row: @Composable (User) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { header() }
        if (list.isEmpty()) item { Text(empty, Modifier.padding(16.dp), color = muted) }
        items(list, key = { it.id }) { row(it) }
    }
}

@Composable
private fun PersonCard(
    user: User, subtitle: String, onAvatar: () -> Unit, onClick: () -> Unit,
    lead: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}
) {
    val now = rememberNow()
    val online = isOnline(user, now)
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(Modifier.clip(CircleShape).clickable(onClick = onAvatar)) { Avatar(user, 50) }
                // hijau saat online, abu-abu saat tidak online
                Box(
                    Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape)
                        .background(Color.White).padding(2.dp).clip(CircleShape)
                        .background(if (online) Color(0xFF22C55E) else Color(0xFF9CA3AF))
                )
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

@Composable
private fun InfoCard(label: String, value: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pageColor).padding(16.dp)) {
        Text(label, color = muted, fontSize = 12.sp)
        Text(value)
    }
}

private data class ChatInfo(
    val text: String, val date: Date?, val unread: Int,
    val mine: Boolean = false, val status: Int = 0
)

// 0 = terkirim (1 centang), 1 = sampai (2 centang), 2 = dibaca (2 centang biru)
@Composable
private fun SentTicks(status: Int) {
    val tint = if (status == 2) Color(0xFF1D9BF0) else muted
    Box(Modifier.padding(end = 4.dp).width(20.dp)) {
        Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint)
        if (status > 0) Icon(Icons.Filled.Check, null, Modifier.padding(start = 5.dp).size(14.dp), tint)
    }
}

@Composable
private fun chatInfo(me: String, other: String): ChatInfo {
    var docs by remember(other) { mutableStateOf(listOf<DocumentSnapshot>()) }
    var readAt by remember(other) { mutableStateOf<Long?>(null) }
    var otherDelivered by remember(other) { mutableStateOf(0L) }
    var otherRead by remember(other) { mutableStateOf(0L) }
    DisposableEffect(other) {
        val chat = FirebaseFirestore.getInstance().collection("chats")
        FirebaseFirestore.getInstance().collection("chats")
            .document(listOf(me, other).sorted().joinToString("_")).collection("state").document(me)
            .set(mapOf("deliveredAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()), SetOptions.merge())
            .document(listOf(me, other).sorted().joinToString("_"))
        val a = chat.collection("messages").orderBy("time", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, _ -> if (snap != null) docs = snap.documents }
        val b = chat.collection("state").document(me).addSnapshotListener { snap, _ ->
            if (snap != null) readAt = snap.time("readAt")?.time ?: 0L
        }
        // status pesan kita: sudah sampai/dibaca oleh lawan chat
        val c = chat.collection("state").document(other).addSnapshotListener { snap, _ ->
            otherDelivered = snap?.time("deliveredAt")?.time ?: 0L
            otherRead = snap?.time("readAt")?.time ?: 0L
        }
        onDispose { a.remove(); b.remove(); c.remove() }
    }
    val last = docs.firstOrNull()
    val text = when {
        last == null -> "Mulai chat"
        last.getBoolean("deleted") == true -> "Pesan dihapus"
        else -> last.getString("text") ?: ""
    }
    val unread = readAt?.let { read ->
        docs.count {
            it.getString("senderId") == other && it.getBoolean("deleted") != true &&
                (it.time("time")?.time ?: 0L) > read
        }
    } ?: 0
    val lastTime = last?.time("time")?.time ?: 0L
    val mine = last != null && last.getString("senderId") == me && last.getBoolean("deleted") != true
    val status = when {
        lastTime <= otherRead -> 2
        lastTime <= otherDelivered -> 1
        else -> 0
    }
    return ChatInfo(text, last?.time("time"), unread, mine, status)
}

@Composable
private fun Profile(user: User, username: String) {
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val doc = FirebaseFirestore.getInstance().collection("users").document(user.id)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val photo = encodePhoto(context, uri)
            if (photo == null) status = "Foto tidak bisa dibaca"
            else doc.set(mapOf("photo" to photo), SetOptions.merge())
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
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
                IconButton(::share) { Icon(Icons.Filled.Share, "Bagikan", tint = Color.White) }
                IconButton({ editing = true }) { Icon(Icons.Filled.Edit, "Edit", tint = Color.White) }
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
                    Icon(Icons.Filled.Add, "Ganti foto",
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
        MenuRow(Icons.Filled.Person, "Akun", "Ubah nama dan About") { editing = true }
        MenuRow(Icons.Filled.Search, "Username",
            if (username.isEmpty()) "Buat username agar mudah dicari" else "@$username") { naming = true }
        MenuRow(Icons.Filled.Lock, "Privasi", "Siapa yang bisa melihat data Anda") { privacy = true }
        MenuRow(Icons.Filled.Notifications, "Notifikasi", "Suara dan izin notifikasi") { notificationSettings() }
        MenuRow(Icons.Filled.Share, "Undang teman", "Bagikan link unduhan ChattingKu") { share() }
        MenuRow(Icons.Filled.Info, "Tentang aplikasi", "ChattingKu versi ${BuildConfig.VERSION_NAME}") {}
        MenuRow(Icons.AutoMirrored.Filled.ExitToApp, "Keluar", "Keluar dari akun ini") {
            lastTab = 0
            FirebaseAuth.getInstance().signOut()
        }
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
                    doc.set(mapOf("name" to name.trim(), "about" to about.trim()), SetOptions.merge())
                        .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
                    editing = false
                }, enabled = name.isNotBlank()) { Text("Simpan") }
            },
            dismissButton = { TextButton({ editing = false }) { Text("Batal") } }
        )
    }
    if (naming) UsernameDialog(user.id, username) { naming = false }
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
private fun FriendStrip(friends: List<User>, onDetail: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(16.dp, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(friends, key = { it.id }) { u ->
            Column(
                Modifier.width(64.dp).clickable { onDetail(u.id) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.clip(CircleShape).background(gradient).padding(2.dp)) { Avatar(u, 56) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(u.name, Modifier.weight(1f, fill = false), fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    VerifiedBadge(u.id)
                }
            }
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
                .addSnapshotListener { snap, _ -> sent = snap?.exists() == true }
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
        db.collection("usernames").document(name).get()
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
    val card = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(20.dp)).background(Color.White)
    LazyColumn(Modifier.fillMaxSize().background(pageColor)) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
                .background(gradient).padding(20.dp)) {
                Text("Tambah teman", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(if (myUsername.isEmpty()) "Buat username di menu Profil agar teman bisa mencari Anda."
                    else "Username Anda: @$myUsername", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
                if (myUsername.isNotEmpty()) TextButton({
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Tambahkan saya di ChattingKu: @$myUsername")
                    context.startActivity(Intent.createChooser(send, "Bagikan username"))
                }, contentPadding = PaddingValues(0.dp)) {
                    Icon(Icons.Filled.Share, null, Modifier.size(16.dp), Color.White)
                    Text("  Bagikan username", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Row(card.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f),
                    placeholder = { Text("Cari username") }, prefix = { Text("@") },
                    singleLine = true, shape = RoundedCornerShape(50))
                Box(Modifier.padding(start = 10.dp).size(52.dp).clip(CircleShape).background(gradient)
                    .clickable(onClick = ::search), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Search, "Cari", tint = Color.White)
                }
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(24.dp, 4.dp), color = muted)
        }
        users.firstOrNull { it.id == foundId }?.let { u ->
            item {
                Column(card) {
                    PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { onDetail(u.id) }, { onDetail(u.id) }) {
                        when {
                            u.id in friendIds -> Text("Teman", color = muted)
                            u.id in requestIds -> Button({ onAccept(u.id) }) { Text("Terima") }
                            sent -> Text("Menunggu", color = muted, fontSize = 12.sp)
                            else -> Button({ onSend(u.id) }) { Text("Tambah") }
                        }
                    }
                }
            }
        }
        item {
            Text("Permintaan pertemanan (${requests.size})", Modifier.padding(20.dp, 12.dp),
                fontWeight = FontWeight.Bold)
            if (requests.isEmpty()) Text("Belum ada permintaan masuk.", Modifier.padding(horizontal = 20.dp), color = muted)
        }
        items(requests, key = { it.id }) { u ->
            Column(card.padding(bottom = 8.dp)) {
                PersonCard(u, "Ingin berteman", { onDetail(u.id) }, { onDetail(u.id) })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ onReject(u.id) }, Modifier.weight(1f)) { Text("Tolak") }
                    Button({ onAccept(u.id) }, Modifier.weight(1f)) { Text("Terima") }
                }
            }
        }
    }
}

@Composable
private fun UsernameDialog(me: String, current: String, onClose: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        if (name == current) return onClose()
        saving = true
        val db = FirebaseFirestore.getInstance()
        val batch = db.batch()
            .set(db.collection("usernames").document(name), mapOf("uid" to me))
            .set(db.collection("users").document(me), mapOf("username" to name), SetOptions.merge())
        if (current.isNotEmpty()) batch.delete(db.collection("usernames").document(current))
        batch.commit()
            .addOnSuccessListener { onClose() }
            .addOnFailureListener {
                saving = false
                error = "Username sudah dipakai atau gagal disimpan"
            }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Username") },
        text = {
            OutlinedTextField(
                name, { name = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' }.take(20) },
                prefix = { Text("@") }, singleLine = true, isError = error.isNotEmpty(),
                supportingText = { Text(error.ifEmpty { "3–20 karakter: huruf, angka, _ atau ." }) }
            )
        },
        confirmButton = { Button(::save, enabled = name.length >= 3 && !saving) { Text("Simpan") } },
        dismissButton = { TextButton(onClose) { Text("Batal") } }
    )
}

@Composable
private fun FooterBar(myself: User, pending: Int) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp, 8.dp)
            .shadow(14.dp, CircleShape).clip(CircleShape).background(Color.White).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { i, (icon, label) ->
            val selected = lastTab == i
            // item aktif melebar menjadi kapsul gradient
            val weight by animateFloatAsState(
                if (selected) 2.2f else 1f,
                spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), label = "width"
            )
            val fill by animateFloatAsState(if (selected) 1f else 0f, tween(250), label = "fill")
            val tint by animateColorAsState(if (selected) Color.White else muted, label = "tint")
            val lift by animateFloatAsState(
                if (selected) 1.15f else 1f,
                spring(Spring.DampingRatioHighBouncy), label = "icon"
            )
            Row(
                Modifier.weight(weight).height(52.dp).clip(CircleShape)
                    .background(gradient, alpha = fill).clickable { lastTab = i },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgedBox(badge = { if (i == 1 && pending > 0) Badge { Text("$pending") } }) {
                    Box(Modifier.scale(lift)) {
                        if (i == 3) Avatar(myself, 26) else Icon(icon, label, tint = tint)
                    }
                }
                AnimatedVisibility(
                    selected,
                    enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()
                ) {
                    Text(label, Modifier.padding(start = 8.dp), color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

private data class Status(val text: String, val time: Date)

@Composable
private fun StatusPage(myself: User, friends: List<User>, onOpen: (User) -> Unit) {
    val db = FirebaseFirestore.getInstance()
    var statuses by remember { mutableStateOf(mapOf<String, Status>()) }
    var editing by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<User?>(null) }
    var error by remember { mutableStateOf("") }
    val ids = friends.map { it.id } + myself.id

    DisposableEffect(ids) {
        val regs = ids.map { id ->
            db.collection("statuses").document(id).addSnapshotListener { snap, _ ->
                val text = snap?.getString("text") ?: ""
                val time = snap?.time("time")
                // status hanya tampil 24 jam
                statuses = if (text.isNotBlank() && time != null &&
                    System.currentTimeMillis() - time.time < 86_400_000
                ) statuses + (id to Status(text, time)) else statuses - id
            }
        }
        onDispose { regs.forEach { it.remove() } }
    }

    val mine = statuses[myself.id]
    val updates = friends.filter { it.id in statuses }.sortedByDescending { statuses[it.id]?.time }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PersonCard(
                myself.copy(name = "${myself.name} (Anda)"), mine?.text ?: "Ketuk untuk membuat status",
                { editing = true }, { editing = true }
            ) { Icon(Icons.Filled.Edit, "Edit status", tint = Color(0xFF0072FF)) }
        }
        item {
            Text("Update teman", Modifier.padding(16.dp, 12.dp), color = muted, fontWeight = FontWeight.Bold)
        }
        if (error.isNotEmpty()) item { Text(error, Modifier.padding(16.dp), color = Color.Red) }
        if (updates.isEmpty()) item { Text("Belum ada status dari teman.", Modifier.padding(16.dp), color = muted) }
        items(updates, key = { it.id }) { u ->
            val status = statuses[u.id] ?: return@items
            PersonCard(u, status.text, { viewing = u }, { viewing = u }) {
                Text(format(status.time, "HH:mm"), color = muted, fontSize = 12.sp)
            }
        }
    }

    viewing?.let { u ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(u.name) },
            text = {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(gradient).padding(32.dp),
                    contentAlignment = Alignment.Center
                ) { Text(statuses[u.id]?.text ?: "", color = Color.White, fontSize = 22.sp) }
            },
            confirmButton = { Button({ viewing = null; onOpen(u) }) { Text("Balas") } },
            dismissButton = { TextButton({ viewing = null }) { Text("Tutup") } }
        )
    }

    if (editing) {
        var input by remember { mutableStateOf(mine?.text ?: "") }
        val doc = db.collection("statuses").document(myself.id)
        fun fail(e: Exception) { error = e.localizedMessage ?: "Gagal" }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Status saya") },
            text = {
                OutlinedTextField(input, { input = it.take(200) },
                    placeholder = { Text("Apa yang sedang Anda pikirkan?") },
                    supportingText = { Text("Terlihat oleh teman selama 24 jam") }, maxLines = 4)
            },
            confirmButton = {
                Button({
                    doc.set(mapOf("text" to input.trim(), "time" to FieldValue.serverTimestamp()))
                        .addOnFailureListener(::fail)
                    editing = false
                }, enabled = input.isNotBlank()) { Text("Bagikan") }
            },
            dismissButton = {
                TextButton({
                    if (mine != null) doc.delete().addOnFailureListener(::fail)
                    editing = false
                }) { Text(if (mine != null) "Hapus" else "Batal") }
            }
        )
    }
}
