package com.chattingku

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Ikon vektor sederhana (24x24) tanpa menambah pustaka ikon tambahan
val AddPersonIcon: ImageVector get() = Fa.AddPerson

// Kunci, untuk "Passkey"
val KeyIcon: ImageVector get() = Fa.Key

// Gembok dengan tanda centang, untuk "Verifikasi dua langkah"
val LockCheckIcon: ImageVector get() = Fa.LockCheck

// Perisai dengan tanda seru, untuk "Notifikasi keamanan"
val ShieldAlertIcon: ImageVector get() = Fa.ShieldAlert

// Mata terbuka dan tercoret, untuk menampilkan atau menyembunyikan password
val EyeIcon: ImageVector get() = Fa.Eye

val EyeOffIcon: ImageVector get() = Fa.EyeOff

// Gelembung pesan, untuk aksi "Kirim pesan" pada pratinjau foto profil
val ChatBubbleIcon: ImageVector get() = Fa.Chat

val CallIcon: ImageVector get() = Fa.Call

val VideoCallIcon: ImageVector get() = Fa.Video

val AttachFileIcon: ImageVector get() = Fa.Attach

val ImageIcon: ImageVector get() = Fa.Image

/**
 * Tombol fitur yang belum jadi: tampil redup dan ditandai nonaktif,
 * ketukannya hanya memunculkan info bahwa fitur masih dalam pengembangan.
 */
@Composable
fun ComingSoonButton(icon: ImageVector, label: String, tint: Color, size: Dp = 40.dp, iconSize: Dp = 22.dp) {
    val context = LocalContext.current
    Box(
        Modifier.size(size).clip(CircleShape)
            .clickable {
                Toast.makeText(context, "Fitur $label sedang dalam pengembangan", Toast.LENGTH_SHORT).show()
            }
            .semantics { disabled() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(iconSize), tint.copy(alpha = 0.45f))
    }
}
