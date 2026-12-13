package com.chattingku

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private var available by mutableStateOf<Update?>(null)

private fun download(context: Context, url: String) =
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

private data class Update(val version: Int, val url: String, val notes: String)

private suspend fun findUpdate(): Update? = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val version = json.getString("tag_name").removePrefix("v").toInt()
        val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
        Update(version, url, json.optString("body")).takeIf { version > BuildConfig.VERSION_CODE }
    }.getOrNull()
}

@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var dismissed by remember { mutableStateOf(0) }

    // Cek saat aplikasi dibuka kembali, lalu tiap 15 menit selama masih terbuka
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                findUpdate()?.let { available = it }
                delay(15 * 60 * 1000L)
            }
        }
    }

    val info = available ?: return
    if (dismissed == info.version) return

    AlertDialog(
        onDismissRequest = { dismissed = info.version },
        title = { Text("Update tersedia") },
        text = { Text("ChattingKu versi 1.0.${info.version} sudah ada.\n\n${info.notes}") },
        confirmButton = { Button({ download(context, info.url) }) { Text("Update") } },
        dismissButton = { TextButton({ dismissed = info.version }) { Text("Nanti") } }
    )
}

// Baris pesan update di daftar chat
@Composable
fun UpdateRow() {
    val context = LocalContext.current
    val info = available ?: return
    Column {
        Row(
            Modifier.fillMaxWidth().clickable { download(context, info.url) }.padding(16.dp, 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(50.dp).clip(CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("ChattingKu", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Versi 1.0.${info.version} tersedia. Ketuk untuk update.",
                    color = Color(0xFF6B7280), fontSize = 14.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            Badge(containerColor = Color(0xFF0072FF), contentColor = Color.White) { Text("Baru") }
        }
        HorizontalDivider(Modifier.padding(start = 80.dp), color = Color(0xFFEDEFF3))
    }
}
