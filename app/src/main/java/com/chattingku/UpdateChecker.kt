package com.chattingku

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
    var update by remember { mutableStateOf<Update?>(null) }
    LaunchedEffect(Unit) { update = findUpdate() }
    val info = update ?: return

    AlertDialog(
        onDismissRequest = { update = null },
        title = { Text("Update tersedia 🚀") },
        text = { Text("ChattingKu versi 1.0.${info.version} sudah ada.\n\n${info.notes}") },
        confirmButton = {
            Button({
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.url)))
            }) { Text("Update") }
        },
        dismissButton = { TextButton({ update = null }) { Text("Nanti") } }
    )
}
