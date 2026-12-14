package com.chattingku

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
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
    Canvas(Modifier.size(size).semantics { contentDescription = "Sematkan" }) {
        val w = this.size.width
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, thick: Float) =
            drawLine(color, Offset(w * x1, w * y1), Offset(w * x2, w * y2), w * thick, StrokeCap.Round)
        line(0.32f, 0.14f, 0.68f, 0.14f, 0.1f)
        line(0.5f, 0.18f, 0.5f, 0.52f, 0.28f)
        line(0.24f, 0.6f, 0.76f, 0.6f, 0.12f)
        line(0.5f, 0.64f, 0.5f, 0.92f, 0.08f)
    }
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
        IconButton(onDone) { Icon(Icons.Filled.ArrowBack, "Batal", tint = Color.White) }
        Text("1", Modifier.weight(1f).padding(start = 12.dp), color = Color.White,
            fontSize = 21.sp, fontWeight = FontWeight.Bold)
        IconButton({ ChatPrefs.togglePin(context, chat); onDone() }) { PinIcon(Color.White, 24.dp) }
        IconButton({ confirm = "delete" }) { Icon(Icons.Filled.Delete, "Hapus chat", tint = Color.White) }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White) }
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
