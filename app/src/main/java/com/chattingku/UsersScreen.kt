@file:OptIn(ExperimentalMaterial3Api::class)

package com.chattingku

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

    DisposableEffect(me) {
        val a = db.collection("users").addSnapshotListener { snap, e ->
            if (e != null) error = e.localizedMessage ?: "Gagal memuat"
            if (snap != null) users = snap.documents.map {
                User(it.id, it.getString("name") ?: "Tanpa nama", it.getString("about") ?: "")
            }.sortedBy { it.name.lowercase() }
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
        containerColor = pageColor,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = lastTab == i, onClick = { lastTab = i },
                        icon = { Icon(icon, contentDescription = null) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF0072FF), selectedTextColor = Color(0xFF0072FF),
                            indicatorColor = Color(0xFFE0EEFF)
                        )
                    )
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .background(gradient).statusBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (lastTab == 0) "Selamat datang" else "ChattingKu",
                            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                        Text(if (lastTab == 0) myself.name else tabs[lastTab].second,
                            color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.clip(CircleShape).background(Color.White).clickable { lastTab = 3 }
                        .padding(2.dp)) { Avatar(myself.name, 46) }
                }
                if (lastTab < 2) TextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text(if (lastTab == 0) "Cari chat" else "Cari nama teman") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true, shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            when (lastTab) {
                0 -> PeopleList("Pesan", friends.filter(::matches), "Belum ada chat. Tambah teman dulu.") { u ->
                    val (text, date) = lastMessage(me, u.id)
                    PersonCard(u, text, { selectedId = u.id }, { onOpen(u) }) {
                        if (date != null) Text(
                            format(date, if (format(date, "ddMMyy") == format(Date(), "ddMMyy")) "HH:mm" else "dd/MM"),
                            color = muted, fontSize = 12.sp
                        )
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

    users.firstOrNull { it.id == selectedId }?.let { u ->
        val isFriend = u.id in friendSince
        ModalBottomSheet(onDismissRequest = { selectedId = null }, containerColor = Color.White) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Avatar(u.name, 96)
                Text(u.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                InfoCard("About", u.about.ifBlank { DEFAULT_ABOUT })
                InfoCard("Status pertemanan", when {
                    !isFriend -> "Belum berteman"
                    else -> friendSince[u.id]?.let { "Berteman sejak " + format(it, "d MMMM yyyy") } ?: "Teman"
                })
                Button({
                    if (isFriend) {
                        selectedId = null
                        onOpen(u)
                    } else addFriend(u.id)
                }, Modifier.fillMaxWidth().height(50.dp)) {
                    Text(if (isFriend) "Kirim Pesan" else "Tambah Teman")
                }
            }
        }
    }
}

@Composable
private fun PeopleList(title: String, list: List<User>, empty: String, row: @Composable (User) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("$title (${list.size})", color = muted, fontWeight = FontWeight.SemiBold) }
        if (list.isEmpty()) item { Text(empty, Modifier.padding(vertical = 16.dp), color = muted) }
        items(list, key = { it.id }) { row(it) }
    }
}

@Composable
private fun Avatar(name: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(gradient), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, fontSize = (size / 2.5).sp,
            fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PersonCard(
    user: User, subtitle: String, onAvatar: () -> Unit, onClick: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Row(Modifier.clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(CircleShape).clickable(onClick = onAvatar)) { Avatar(user.name, 52) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(user.name, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
    }
}

@Composable
private fun InfoCard(label: String, value: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pageColor).padding(16.dp)) {
        Text(label, color = muted, fontSize = 12.sp)
        Text(value)
    }
}

@Composable
private fun lastMessage(me: String, other: String): Pair<String, Date?> {
    var last by remember(other) { mutableStateOf<Pair<String, Date?>>("Mulai chat" to null) }
    DisposableEffect(other) {
        val chatId = listOf(me, other).sorted().joinToString("_")
        val reg = FirebaseFirestore.getInstance().collection("chats").document(chatId)
            .collection("messages").orderBy("time", Query.Direction.DESCENDING).limit(1)
            .addSnapshotListener { snap, _ ->
                snap?.documents?.firstOrNull()?.let { val text = if (it.getBoolean("deleted") == true) "Pesan dihapus" else it.getString("text") ?: ""
                    last = text to it.time("time") }
            }
        onDispose { reg.remove() }
    }
    return last
}

@Composable
private fun Contacts(friends: List<User>, onDetail: (String) -> Unit, onOpen: (User) -> Unit) {
    var page by remember { mutableStateOf(0) }
    TabRow(selectedTabIndex = page, containerColor = pageColor) {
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
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(user.name, 96)
        Text(FirebaseAuth.getInstance().currentUser?.email ?: "", color = muted)
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(),
            label = { Text("Nama") }, singleLine = true, shape = RoundedCornerShape(16.dp))
        OutlinedTextField(about, { about = it.take(140) }, Modifier.fillMaxWidth(),
            label = { Text("About") }, placeholder = { Text(DEFAULT_ABOUT) },
            supportingText = { Text("${about.length}/140") }, maxLines = 3, shape = RoundedCornerShape(16.dp))
        Button({
            FirebaseFirestore.getInstance().collection("users").document(user.id)
                .set(mapOf("name" to name.trim(), "about" to about.trim()))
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
