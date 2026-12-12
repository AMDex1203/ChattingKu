package com.chattingku

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

private var lastTab by mutableStateOf(0)
private val gradient = Brush.horizontalGradient(
    listOf(Color(0xFF00C6FF), Color(0xFF0072FF), Color(0xFF6A5BFF))
)
private val tabs = listOf(
    Icons.Filled.Home to "Beranda", Icons.Filled.AddCircle to "Tambah",
    Icons.Filled.Call to "Kontak", Icons.Filled.Person to "Profil"
)

@Composable
fun UsersScreen(me: String, onOpen: (User) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var users by remember { mutableStateOf(listOf<User>()) }
    var friendIds by remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf("") }

    DisposableEffect(me) {
        val a = db.collection("users").addSnapshotListener { snap, e ->
            if (e != null) error = e.localizedMessage ?: "Gagal memuat"
            if (snap != null) users = snap.documents
                .map { User(it.id, it.getString("name") ?: "Tanpa nama") }
                .sortedBy { it.name.lowercase() }
        }
        val b = db.collection("users").document(me).collection("friends")
            .addSnapshotListener { snap, e ->
                if (e != null) error = e.localizedMessage ?: "Gagal memuat"
                if (snap != null) friendIds = snap.documents.map { it.id }.toSet()
            }
        onDispose { a.remove(); b.remove() }
    }

    val friends = users.filter { it.id in friendIds }
    val myName = users.firstOrNull { it.id == me }?.name ?: ""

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
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = lastTab == i, onClick = { lastTab = i },
                        icon = { Icon(icon, contentDescription = null) }, label = { Text(label) }
                    )
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            Box(Modifier.fillMaxWidth().background(gradient).statusBarsPadding().padding(20.dp)) {
                Text(
                    if (lastTab == 0) "Halo, $myName" else tabs[lastTab].second,
                    color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold
                )
            }
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            when (lastTab) {
                0 -> PeopleList(friends, "Belum ada teman. Buka menu Tambah.") { user ->
                    PersonRow(user, { LastMessage(me, user.id) }, { onOpen(user) })
                }
                1 -> {
                    var search by remember { mutableStateOf("") }
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(12.dp),
                        placeholder = { Text("Cari nama teman") }, singleLine = true,
                        shape = RoundedCornerShape(24.dp))
                    val found = users.filter { it.id != me && it.name.contains(search.trim(), true) }
                    PeopleList(found, "Pengguna tidak ditemukan") { user ->
                        PersonRow(user, trailing = {
                            val added = user.id in friendIds
                            Button({ addFriend(user.id) }, enabled = !added) {
                                Text(if (added) "Teman" else "Tambah")
                            }
                        })
                    }
                }
                2 -> Contacts(friends, onOpen)
                else -> Profile(me, myName)
            }
        }
    }
}

@Composable
private fun PeopleList(list: List<User>, empty: String, row: @Composable (User) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        if (list.isEmpty()) item { Text(empty, Modifier.padding(24.dp)) }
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
private fun PersonRow(
    user: User,
    subtitle: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    ListItem(
        headlineContent = { Text(user.name, fontWeight = FontWeight.SemiBold) },
        supportingContent = subtitle,
        leadingContent = { Avatar(user.name, 48) },
        trailingContent = trailing,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    )
}

@Composable
private fun LastMessage(me: String, other: String) {
    var last by remember(other) { mutableStateOf("Mulai chat") }
    DisposableEffect(other) {
        val chatId = listOf(me, other).sorted().joinToString("_")
        val reg = FirebaseFirestore.getInstance().collection("chats").document(chatId)
            .collection("messages").orderBy("time", Query.Direction.DESCENDING).limit(1)
            .addSnapshotListener { snap, _ ->
                snap?.documents?.firstOrNull()?.getString("text")?.let { last = it }
            }
        onDispose { reg.remove() }
    }
    Text(last, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Contacts(friends: List<User>, onOpen: (User) -> Unit) {
    var page by remember { mutableStateOf(0) }
    TabRow(selectedTabIndex = page) {
        listOf("Kontak", "Riwayat Telepon").forEachIndexed { i, title ->
            Tab(selected = page == i, onClick = { page = i }, text = { Text(title) })
        }
    }
    if (page == 0) PeopleList(friends, "Belum ada kontak") { user ->
        PersonRow(user, onClick = { onOpen(user) })
    } else Text("Belum ada riwayat. Fitur telepon belum tersedia.", Modifier.padding(24.dp))
}

@Composable
private fun Profile(me: String, myName: String) {
    var name by remember(myName) { mutableStateOf(myName) }
    var status by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Avatar(myName, 96)
        Text(FirebaseAuth.getInstance().currentUser?.email ?: "")
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(),
            label = { Text("Nama") }, singleLine = true)
        Button({
            FirebaseFirestore.getInstance().collection("users").document(me)
                .set(mapOf("name" to name.trim()))
                .addOnSuccessListener { status = "Tersimpan" }
                .addOnFailureListener { status = it.localizedMessage ?: "Gagal" }
        }, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { Text("Simpan") }
        if (status.isNotEmpty()) Text(status)
        OutlinedButton({
            lastTab = 0
            FirebaseAuth.getInstance().signOut()
        }, Modifier.fillMaxWidth()) { Text("Keluar") }
    }
}
