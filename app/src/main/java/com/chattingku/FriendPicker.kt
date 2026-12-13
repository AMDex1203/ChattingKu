package com.chattingku

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Tombol di kanan bawah Beranda untuk membuka daftar teman
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.FriendButton(friends: List<User>, onChat: (User) -> Unit, onDetail: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.align(Alignment.BottomEnd).padding(20.dp).shadow(8.dp, CircleShape).size(58.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF))))
            .clickable { open = true },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Person, "Daftar teman", Modifier.size(28.dp), Color.White) }

    if (open) ModalBottomSheet(onDismissRequest = { open = false }) {
        Text("Daftar teman (${friends.size})", Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp),
            fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (friends.isEmpty()) Text("Belum ada teman.", Modifier.padding(20.dp))
        LazyColumn(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            items(friends.sortedBy { it.name.lowercase() }, key = { it.id }) { u ->
                PersonCard(u, u.about.ifBlank { DEFAULT_ABOUT },
                    { open = false; onDetail(u.id) }, { open = false; onChat(u) })
            }
        }
    }
}
