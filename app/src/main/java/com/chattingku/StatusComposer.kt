package com.chattingku

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// warna latar status teks, disimpan sebagai angka urutannya
internal val STATUS_COLORS = listOf(
    Color(0xFF0072FF), Color(0xFF6A5BFF), Color(0xFF00897B), Color(0xFFC2185B),
    Color(0xFFE65100), Color(0xFF5D4037), Color(0xFF37474F)
)

internal fun statusColor(index: Int) = STATUS_COLORS[Math.floorMod(index, STATUS_COLORS.size)]

// Layar buat status bergaya WhatsApp: teks di latar berwarna, atau pratinjau foto/video dengan keterangan
@Composable
internal fun StatusComposer(
    input: String, onInput: (String) -> Unit, picked: Uri?, color: Int, busy: Boolean, error: String,
    onColor: () -> Unit, onPick: () -> Unit, onRemoveMedia: () -> Unit, onSend: () -> Unit, onClose: () -> Unit
) {
    val context = LocalContext.current
    var preview by remember(picked) { mutableStateOf<Bitmap?>(null) }
    val video = remember(picked) { picked?.let { context.contentResolver.getType(it)?.startsWith("video") } == true }
    LaunchedEffect(picked) {
        val uri = picked ?: return@LaunchedEffect
        preview = withContext(Dispatchers.IO) {
            runCatching {
                if (video) MediaMetadataRetriever().run {
                    try { setDataSource(context, uri); frameAtTime } finally { release() }
                } else {
                    fun open() = context.contentResolver.openInputStream(uri)!!
                    val source = open().use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                    }!!
                    val turn = open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
                    val degrees = when (turn) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
                    Bitmap.createBitmap(source, 0, 0, source.width, source.height,
                        Matrix().apply { postRotate(degrees) }, true)
                }
            }.getOrNull()
        }
    }
    // diukur di jendela utama, karena di dalam dialog nilainya bisa nol
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    fun back() {
        if (!busy) { if (picked != null) onRemoveMedia() else onClose() }
    }

    Dialog({ back() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialog()
        BackHandler { back() }
        Box(Modifier.fillMaxSize().background(if (picked == null) statusColor(color) else Color.Black)) {
            preview?.takeIf { picked != null }?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize())
                if (video) Icon(Fa.PlayArrow, "Video", Modifier.align(Alignment.Center).size(64.dp),
                    Color.White.copy(alpha = 0.85f))
            }
            Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom).imePadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) {
                    RoundButton(Color.Black.copy(alpha = 0.3f), { back() }) {
                        Icon(Fa.Close, "Tutup", Modifier.size(22.dp), Color.White)
                    }
                    if (picked == null) RoundButton(Color.Black.copy(alpha = 0.3f), onColor) {
                        Icon(Fa.Palette, "Ganti warna", Modifier.size(22.dp), Color.White)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (picked == null) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) {
                            withFrameNanos { }
                            focus.requestFocus()
                        }
                        val style = TextStyle(color = Color.White, fontSize = 28.sp, lineHeight = 36.sp,
                            textAlign = TextAlign.Center)
                        BasicTextField(
                            input, onInput, Modifier.fillMaxWidth().padding(28.dp).focusRequester(focus),
                            enabled = !busy, textStyle = style, cursorBrush = SolidColor(Color.White),
                            decorationBox = { field ->
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (input.isEmpty()) Text("Ketik status", style = style,
                                        color = Color.White.copy(alpha = 0.55f))
                                    field()
                                }
                            }
                        )
                    }
                    if (busy) CircularProgressIndicator(color = Color.White)
                }
                if (error.isNotEmpty()) Text(error, Modifier.fillMaxWidth().background(Color(0xFFB91C1C)).padding(10.dp),
                    color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
                    if (picked == null) {
                        RoundButton(Color.Black.copy(alpha = 0.3f), { if (!busy) onPick() }) {
                            Icon(Fa.Image, "Foto atau video", Modifier.size(24.dp), Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                    } else {
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                                .background(Color(0xCC1F2937)).padding(18.dp, 14.dp)
                        ) {
                            if (input.isEmpty()) Text("Tambahkan keterangan…", color = Color(0xFF9CA3AF), fontSize = 16.sp)
                            BasicTextField(input, onInput, Modifier.fillMaxWidth(), enabled = !busy, maxLines = 4,
                                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                                cursorBrush = SolidColor(Color.White))
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    if (!busy && (picked != null || input.isNotBlank())) RoundButton(Color(0xFF25D366), onSend) {
                        Icon(Fa.Send, "Kirim status", Modifier.size(22.dp), Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(color: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(50.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { content() }
}
