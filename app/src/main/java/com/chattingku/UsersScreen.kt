@file:OptIn(ExperimentalMaterial3Api::class)

package com.chattingku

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
    Icons.Filled.Call to "Kontak", Icons.Filled.Person to "Profil"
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
    var query by remember(lastTab) { mutableStateOf("") }
    var searching by remember(lastTab) { mutableStateOf(false) }

    DisposableEffect(me) {
        val a = db.collection("users").addSnapshotListener { snap, e ->
            if (e != null) error = e.localizedMessage ?: "Gagal memuat"
            if (snap != null) users = snap.documents.map { it.toUser() }.sortedBy { it.name.lowercase() }
        }
        val b = db.collection("users").document(me).collection("friends")
            .addSnapshotListener { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Gagal memuat"
                if (snap != null) friendSince = snap.documents.associate { it.id to it.time("since") }
            }
        onDispose { a.remove(); b.remove() }
    }

    val myself = users.firstOrNull { it.id == me } ?: User(me, "")
    val friends = users.filter { it.id in friendSince }
    fun matches(u: User) = u.name.contains(query.trim(), ignoreCase = true)

    fun addFriend(id: String) {
        val data = mapOf("since" to FieldValue.serverTimestamp())
        val col = db.collection("users")
        db.batch()
            .set(col.document(me).collection("friends").document(id), data)
            .set(col.document(id).collection("friends").document(me), data)
            .commit()
            .addOnFailureListener { error = it.localizedMessage ?: "Gagal menambah teman" }
    }

    Scaffold(
        containerColor = Color.White,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, (icon, label) ->
                    val scale by animateFloatAsState(
                        if (lastTab == i) 1.2f else 1f,
                        spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "icon"
                    )
                    NavigationBarItem(
                        selected = lastTab == i, onClick = { lastTab = i },
                        icon = { Icon(icon, contentDescription = null, Modifier.scale(scale)) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF0072FF), selectedTextColor = Color(0xFF0072FF),
                            indicatorColor = Color(0xFFE0EEFF)
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding()).clipToBounds()) {
        Column(Modifier.fillMaxSize()) {
            Row(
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
                if (lastTab < 2) IconButton({ searching = !searching; query = "" }) {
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
                        0 -> PeopleList("Pesan", friends.filter(::matches), "Belum ada chat. Tambah teman dulu.", { UpdateRow() }) { u ->
                            val info = chatInfo(me, u.id)
                    PersonCard(u, info.text, { selectedId = u.id }, { onOpen(u) }) {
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
                1 -> PeopleList("Pengguna", users.filter { it.id != me && matches(it) }, "Pengguna tidak ditemukan") { u ->
                            PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { selectedId = u.id }, { selectedId = u.id }) {
                                val added = u.id in friendSince
                                Button({ addFriend(u.id) }, enabled = !added) { Text(if (added) "Teman" else "Tambah") }
                            }
                        }
                        2 -> Contacts(friends, { selectedId = it }, onOpen)
                        else -> Profile(myself)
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
                } else addFriend(u.id)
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
                Text(u.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                InfoCard("About", u.about.ifBlank { DEFAULT_ABOUT })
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
    trailing: @Composable () -> Unit = {}
) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(Modifier.clip(CircleShape).clickable(onClick = onAvatar)) { Avatar(user, 50) }
                if (rememberOnline(user)) Box(
                    Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape)
                        .background(Color.White).padding(2.dp).clip(CircleShape).background(Color(0xFF22C55E))
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(user.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

private data class ChatInfo(val text: String, val date: Date?, val unread: Int)

@Composable
private fun chatInfo(me: String, other: String): ChatInfo {
    var docs by remember(other) { mutableStateOf(listOf<DocumentSnapshot>()) }
    var readAt by remember(other) { mutableStateOf<Long?>(null) }
    DisposableEffect(other) {
        val chat = FirebaseFirestore.getInstance().collection("chats")
            .document(listOf(me, other).sorted().joinToString("_"))
        val a = chat.collection("messages").orderBy("time", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, _ -> if (snap != null) docs = snap.documents }
        val b = chat.collection("state").document(me).addSnapshotListener { snap, _ ->
            if (snap != null) readAt = snap.time("readAt")?.time ?: 0L
        }
        onDispose { a.remove(); b.remove() }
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
    return ChatInfo(text, last?.time("time"), unread)
}

@Composable
private fun Contacts(friends: List<User>, onDetail: (String) -> Unit, onOpen: (User) -> Unit) {
    var page by remember { mutableStateOf(0) }
    TabRow(selectedTabIndex = page, containerColor = Color.White) {
        listOf("Kontak", "Riwayat Telepon").forEachIndexed { i, title ->
            Tab(selected = page == i, onClick = { page = i }, text = { Text(title) })
        }
    }
    if (page == 0) PeopleList("Kontak", friends, "Belum ada kontak") { u ->
        PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT }, { onDetail(u.id) }, { onOpen(u) })
    } else Text("Belum ada riwayat. Fitur telepon belum tersedia.", Modifier.padding(24.dp), color = muted)
}

@Composable
private fun Profile(user: User) {
    var name by remember(user.name) { mutableStateOf(user.name) }
    var about by remember(user.about) { mutableStateOf(user.about) }
    var status by remember { mutableStateOf("") }
    val context = LocalContext.current
    val doc = FirebaseFirestore.getInstance().collection("users").document(user.id)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val photo = encodePhoto(context, uri)
            if (photo == null) status = "Foto tidak bisa dibaca"
            else doc.set(mapOf("photo" to photo), SetOptions.merge())
                .addOnSuccessListener { status = "Foto diperbarui" }
                .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
        }
    }
    val email = FirebaseAuth.getInstance().currentUser?.email ?: ""
    val local = email.substringBefore('@')
    val masked = local.take((local.length - 1).coerceIn(1, 5)) + "***@" + email.substringAfter('@')
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(user, 96)
        TextButton({
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("Ganti foto profil") }
        Text(masked, color = muted)
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(),
            label = { Text("Nama") }, singleLine = true, shape = RoundedCornerShape(16.dp))
        OutlinedTextField(about, { about = it.take(140) }, Modifier.fillMaxWidth(),
            label = { Text("About") }, placeholder = { Text(DEFAULT_ABOUT) },
            supportingText = { Text("${about.length}/140") }, maxLines = 3, shape = RoundedCornerShape(16.dp))
        Button({
            doc.set(mapOf("name" to name.trim(), "about" to about.trim()), SetOptions.merge())
                .addOnSuccessListener { status = "Tersimpan" }
                .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
        }, Modifier.fillMaxWidth().height(50.dp), enabled = name.isNotBlank()) { Text("Simpan") }
        if (status.isNotEmpty()) Text(status)
        OutlinedButton({
            lastTab = 0
            FirebaseAuth.getInstance().signOut()
        }, Modifier.fillMaxWidth()) { Text("Keluar") }
    }
}
