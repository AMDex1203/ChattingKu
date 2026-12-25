package com.chattingku

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Sematan, chat tersembunyi, dan batas "sudah dibersihkan". Hanya berlaku di HP ini.
object ChatPrefs {
    private var version by mutableIntStateOf(0)
    private fun prefs(c: Context) = c.getSharedPreferences("chat_prefs", Context.MODE_PRIVATE)

    fun pinned(c: Context, chat: String) = version.let { prefs(c).getBoolean("pin_$chat", false) }
    fun hidden(c: Context, chat: String) = version.let { prefs(c).getBoolean("hidden_$chat", false) }
    fun cleared(c: Context, chat: String) = version.let { prefs(c).getLong("cleared_$chat", 0L) }

    fun togglePin(c: Context, chat: String) {
        prefs(c).edit().putBoolean("pin_$chat", !pinned(c, chat)).apply()
        version++
    }

    fun clear(c: Context, chat: String, upTo: Long) {
        prefs(c).edit().putLong("cleared_$chat", maxOf(upTo, cleared(c, chat))).apply()
        version++
    }

    fun hide(c: Context, chat: String) {
        prefs(c).edit().putBoolean("hidden_$chat", true).putBoolean("pin_$chat", false).apply()
        version++
    }
}

@Composable
fun PinIcon(color: Color, size: Dp) {
    androidx.compose.material3.Icon(Fa.Pin, "Sematkan", Modifier.size(size), color)
}

// Menu di atas saat satu chat ditahan
@Composable
fun SelectionBar(me: String, other: User, onDone: () -> Unit) {
    val context = LocalContext.current
    val chat = listOf(me, other.id).sorted().joinToString("_")
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") } // "delete" atau "clear"
    BackHandler(onBack = onDone)
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF0072FF)).statusBarsPadding()
            .height(60.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onDone) { Icon(Fa.ArrowBack, "Batal", tint = Color.White) }
        Text("1", Modifier.weight(1f).padding(start = 12.dp), color = Color.White,
            fontSize = 21.sp, fontWeight = FontWeight.Bold)
        IconButton({ ChatPrefs.togglePin(context, chat); onDone() }) { PinIcon(Color.White, 24.dp) }
        IconButton({ confirm = "delete" }) { Icon(Fa.Delete, "Hapus chat", tint = Color.White) }
        Box {
            IconButton({ menu = true }) { Icon(Fa.MoreVert, "Menu", tint = Color.White) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Bersihkan chat") }, { menu = false; confirm = "clear" })
            }
        }
    }
    if (confirm.isNotEmpty()) AlertDialog(
        onDismissRequest = { confirm = "" },
        title = { Text(if (confirm == "delete") "Hapus chat?" else "Bersihkan chat?") },
        text = { Text("Pesan dengan ${other.name} dihapus dari HP ini saja.") },
        confirmButton = {
            TextButton({
                ChatRepository.clearChat(context, chat)
                if (confirm == "delete") ChatPrefs.hide(context, chat)
                onDone()
            }) { Text(if (confirm == "delete") "Hapus" else "Bersihkan") }
        },
        dismissButton = { TextButton({ confirm = "" }) { Text("Batal") } }
    )
}
