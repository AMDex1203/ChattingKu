package com.chattingku

import android.content.Context
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.MainScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.*
import androidx.core.content.FileProvider
import android.provider.Settings
import android.os.Build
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

private var progress by mutableStateOf<Float?>(null) // null = tidak sedang mengunduh
private var sizeText by mutableStateOf("")
private var apk by mutableStateOf<File?>(null)
private var failed by mutableStateOf("")
private val updateScope = MainScope()

// Unduh APK di dalam aplikasi; tetap berjalan walau dialog ditutup
private fun downloadUpdate(context: Context, info: Update) {
    if (progress != null) return
    progress = 0f
    failed = ""
    sizeText = ""
    val app = context.applicationContext
    updateScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val folder = File(app.cacheDir, "update").apply { mkdirs() }
                folder.listFiles()?.forEach { it.delete() }
                val part = File(folder, "update.part")
                val conn = URL(info.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                check(conn.responseCode == 200) { "Server ${conn.responseCode}" }
                val total = conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { input ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            done += count
                            if (total > 0) progress = done.toFloat() / total
                            sizeText = "%.1f MB".format(done / 1048576f) +
                                if (total > 0) " / %.1f MB".format(total / 1048576f) else ""
                        }
                    }
                }
                check(total <= 0 || done == total) { "Unduhan terputus" }
                File(folder, "ChattingKu.apk").also { check(part.renameTo(it)) }
            }
        }
        progress = null
        result.onSuccess { apk = it; install(app, it) }
            .onFailure { failed = "Gagal mengunduh. Periksa koneksi lalu coba lagi." }
    }
}

private fun install(context: Context, file: File) {
    val intent = if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
        // izin sekali saja: "Instal aplikasi tidak dikenal"
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    } else {
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.files", file),
                "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// Bar gradasi yang bergerak halus dengan kilau berjalan
@Composable
private fun LoadingBar(value: Float) {
    val smooth by animateFloatAsState(value, tween(300), label = "bar")
    val shine by rememberInfiniteTransition(label = "shine").animateFloat(
        -0.3f, 1.3f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "x"
    )
    Canvas(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Color(0xFFE3ECF7))) {
        val filled = size.width * smooth
        clipRect(right = filled) {
            drawRect(Brush.horizontalGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF))))
            val x = filled * shine
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                    startX = x - 60f, endX = x + 60f
                )
            )
        }
    }
}

private data class Update(val version: Int, val url: String, val notes: String)

private suspend fun findUpdate(): Update? = withContext(Dispatchers.IO) {
    runCatching {
        val t0 = System.currentTimeMillis()
        val apiUrl = "https://api.github.com/repos/${BuildConfig.REPO}/releases/latest"
        val conn = URL(apiUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        DebugLog.http("Update/cek-versi", "GET", apiUrl, conn.responseCode, System.currentTimeMillis() - t0)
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

    // Cek saat aplikasi dibuka kembali, lalu tiap 15 menit selama masih terbuka
    LaunchedEffect(lifecycle) {
        // ingat update wajib, supaya tidak bisa dilewati dengan mematikan internet
        val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
        val saved = prefs.getInt("version", 0)
        if (saved > BuildConfig.VERSION_CODE) available =
            Update(saved, prefs.getString("url", "") ?: "", prefs.getString("notes", "") ?: "")
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                findUpdate()?.let {
                    available = it
                    prefs.edit().putInt("version", it.version).putString("url", it.url)
                        .putString("notes", it.notes).apply()
                }
                delay(15 * 60 * 1000L)
            }
        }
    }

    val info = available ?: return

    val busy = progress
    val ready = apk
    val brand = Brush.linearGradient(listOf(Color(0xFF00B4FF), Color(0xFF0072FF), Color(0xFF6A5BFF)))
    val muted = Color(0xFF6B7280)
    // GitHub memotong judul commit yang panjang dengan "…" lalu menyambungnya di paragraf berikut
    val notes = info.notes.replace("\r", "").replace(Regex("…\n+…"), "").trim()

    // wajib: tidak bisa ditutup dengan tombol kembali atau ketuk di luar
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false,
            usePlatformDefaultWidth = false)
    ) {
        Surface(
            Modifier.padding(horizontal = 24.dp, vertical = 16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp), color = Color.White
        ) {
            // seluruh isi bisa digulir, jadi catatan sepanjang apa pun tetap terbaca
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(
                    Modifier.fillMaxWidth().background(brand).padding(20.dp, 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(80.dp).clip(CircleShape).background(Color.White).padding(4.dp)) {
                        Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize().clip(CircleShape))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (busy != null) "Sedang mengunduh…" else if (ready != null) "Siap dipasang"
                        else "Versi baru sudah hadir!",
                        color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "1.0.${BuildConfig.VERSION_CODE}  →  1.0.${info.version}",
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f))
                            .padding(14.dp, 5.dp),
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                }
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (busy != null) {
                        LoadingBar(busy)
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("${(busy * 100).toInt()}%", color = Color(0xFF0072FF), fontWeight = FontWeight.Bold)
                            Text(sizeText, color = muted, fontSize = 13.sp)
                        }
                        Text("Jangan tutup aplikasi sampai unduhan selesai.", color = muted, fontSize = 13.sp)
                    } else {
                        Text(
                            if (ready != null) "Unduhan selesai. Tinggal pasang, chat Anda tetap aman."
                            else "Perbarui ChattingKu untuk lanjut mengobrol.",
                            color = muted, fontSize = 14.sp
                        )
                        if (notes.isNotBlank()) Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFF3F6FC)).padding(16.dp)
                        ) {
                            Text("Apa yang baru", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(notes, fontSize = 14.sp, lineHeight = 21.sp, color = Color(0xFF374151))
                        }
                        if (failed.isNotEmpty()) Text(failed, color = Color(0xFFB91C1C), fontSize = 14.sp)
                        Button({
                            if (ready != null && ready.exists()) install(context, ready)
                            else downloadUpdate(context, info)
                        }, Modifier.fillMaxWidth().height(50.dp)) {
                            Text(if (ready != null) "Pasang sekarang" else if (failed.isNotEmpty()) "Coba lagi"
                                else "Perbarui sekarang", fontWeight = FontWeight.Bold)
                        }
                        // cadangan bila unduhan di aplikasi gagal, agar pengguna tidak terkunci
                        if (failed.isNotEmpty()) TextButton({
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.url)))
                        }, Modifier.fillMaxWidth()) { Text("Unduh lewat browser") }
                    }
                }
            }
        }
    }
}

// Baris pesan update di daftar chat
@Composable
fun UpdateRow() {
    val info = available ?: return
    Column {
        Row(
            Modifier.fillMaxWidth().padding(16.dp, 10.dp),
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
