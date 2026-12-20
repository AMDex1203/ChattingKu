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
private fun pathIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        fill = SolidColor(Color.Black)
    ).build()

// Orang dengan tanda plus, untuk "Tambah akun"
val AddPersonIcon: ImageVector = pathIcon(
    "AddPerson",
    "M15,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM6,10L6,7L4,7v3L1,10v2h3v3h2v-3h3v-2L6,10zM15,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z"
)

// Kunci, untuk "Passkey"
val KeyIcon: ImageVector = pathIcon(
    "Key",
    "M12.65,10C11.83,7.67 9.61,6 7,6c-3.31,0 -6,2.69 -6,6s2.69,6 6,6c2.61,0 4.83,-1.67 5.65,-4H17v4h4v-4h2v-4H12.65zM7,14c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2z"
)

// Gembok dengan tanda centang, untuk "Verifikasi dua langkah"
val LockCheckIcon: ImageVector = pathIcon(
    "LockCheck",
    "M7,10V7C7,4.24 9.24,2 12,2s5,2.24 5,5v3h-2V7c0,-1.66 -1.34,-3 -3,-3S9,5.34 9,7v3Z M4,10L20,10L20,22L4,22Z M8.5,15.2L11.6,18.3L17,12.9L15.2,11.1L11.6,14.7L10.3,13.4Z"
)

// Perisai dengan tanda seru, untuk "Notifikasi keamanan"
val ShieldAlertIcon: ImageVector = pathIcon(
    "ShieldAlert",
    "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4z M11,7h2v6h-2z M11,15h2v2h-2z"
)

// Mata terbuka dan tercoret, untuk menampilkan atau menyembunyikan password
val EyeIcon: ImageVector = pathIcon(
    "Eye",
    "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z"
)

val EyeOffIcon: ImageVector = pathIcon(
    "EyeOff",
    "M12,7c2.76,0 5,2.24 5,5 0,0.65 -0.13,1.26 -0.36,1.83l2.92,2.92c1.51,-1.26 2.7,-2.89 3.43,-4.75 -1.73,-4.39 -6,-7.5 -11,-7.5 -1.4,0 -2.74,0.25 -3.98,0.7l2.16,2.16C10.74,7.13 11.35,7 12,7zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2zM11.84,9.02l3.15,3.15 0.02,-0.16c0,-1.66 -1.34,-3 -3,-3l-0.17,0.01z"
)

// Gelembung pesan, untuk aksi "Kirim pesan" pada pratinjau foto profil
val ChatBubbleIcon: ImageVector = pathIcon(
    "ChatBubble",
    "M20,2L4,2c-1.1,0 -1.99,0.9 -1.99,2L2,22l4,-4h14c1.1,0 2,-0.9 2,-2L22,4c0,-1.1 -0.9,-2 -2,-2zM6,9h12v2L6,11L6,9zM14,14L6,14v-2h8v2zM18,8L6,8L6,6h12v2z"
)

val CallIcon: ImageVector = pathIcon(
    "Call",
    "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z"
)

val VideoCallIcon: ImageVector = pathIcon(
    "VideoCall",
    "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z"
)

val AttachFileIcon: ImageVector = pathIcon(
    "AttachFile",
    "M16.5,6v11.5c0,2.21 -1.79,4 -4,4s-4,-1.79 -4,-4V5c0,-1.38 1.12,-2.5 2.5,-2.5s2.5,1.12 2.5,2.5v10.5c0,0.55 -0.45,1 -1,1s-1,-0.45 -1,-1V6H10v9.5c0,1.38 1.12,2.5 2.5,2.5s2.5,-1.12 2.5,-2.5V5c0,-2.21 -1.79,-4 -4,-4S7,2.79 7,5v12.5c0,3.04 2.46,5.5 5.5,5.5s5.5,-2.46 5.5,-5.5V6h-1.5z"
)

val ImageIcon: ImageVector = pathIcon(
    "Image",
    "M21,19V5c0,-1.1 -0.9,-2 -2,-2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2zM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5z"
)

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
