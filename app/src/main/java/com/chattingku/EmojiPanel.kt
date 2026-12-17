package com.chattingku

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator

private val categories = listOf(
    "😀" to "😀😃😄😁😆😅😂🤣😊😇🙂🙃😉😌😍🥰😘😗😙😚😋😛😝😜🤪🤨🧐🤓😎🤩🥳😏😒😞😔😟😕🙁😣😖😫😩🥺😢😭😤😠😡🤬🤯😳🥵🥶😱😨😰😥😓🤗🤔🤭🤫🤥😶😐😑😬🙄😯😦😧😮😲🥱😴🤤😪😵🤐🥴🤢🤮🤧😷🤒🤕🤑🤠😈👿👹👺🤡💩👻💀👽👾🤖🎃",
    "👍" to "👋🤚🖐✋🖖👌🤏✌🤞🤟🤘🤙👈👉👆👇☝👍👎✊👊🤛🤜👏🙌👐🤲🤝🙏✍💅🤳💪🦵🦶👂👃🧠👀👅👄💋",
    "❤️" to "❤🧡💛💚💙💜🖤🤍🤎💔💕💞💓💗💖💘💝💟☮✝☪🕉☯♈♉♊♋♌♍♎♏♐♑♒♓✅✔❌❎➕➖➗✖‼⁉❓❔❕❗💯🔥✨⭐🌟💫⚡💥💢💦💨",
    "🐶" to "🐶🐱🐭🐹🐰🦊🐻🐼🐨🐯🦁🐮🐷🐸🐵🙈🙉🙊🐔🐧🐦🐤🦆🦅🦉🦇🐺🐗🐴🦄🐝🐛🦋🐌🐞🐜🐢🐍🦎🐙🦑🦐🦀🐡🐠🐟🐬🐳🐋🦈🐊🐅🐆🦓🦍🐘🦏🐪🐫🦒🐃🐂🐄🐎🐖🐏🐑🐐🦌🐕🐩🐈🐓🦃🦚🦜🌵🎄🌲🌳🌴🌱🌿☘🍀🍁🍂🍃🌺🌸🌼🌻🌹🥀🌷💐🍄🌍🌙☀⛅☁🌈❄☃🌊",
    "🍔" to "🍏🍎🍐🍊🍋🍌🍉🍇🍓🍈🍒🍑🥭🍍🥥🥝🍅🍆🥑🥦🥬🥒🌽🥕🥔🍠🥐🍞🥖🧀🥚🍳🥞🥓🥩🍗🍖🌭🍔🍟🍕🥪🌮🌯🥗🍝🍜🍲🍛🍣🍱🥟🍤🍙🍚🍘🍥🍡🍧🍨🍦🥧🍰🎂🍮🍭🍬🍫🍿🍩🍪🌰🥜🍯🥛🍼☕🍵🥤🍶🍺🍻🥂🍷🥃🍸🍹🍾",
    "⚽" to "⚽🏀🏈⚾🥎🎾🏐🏉🎱🏓🏸🥅🏒🏏⛳🏹🎣🥊🥋⛸🛹🎿🏂🏆🥇🥈🥉🏅🎪🎭🎨🎬🎤🎧🎼🎹🥁🎷🎺🎸🎻🎲🎯🎳🎮🎰🧩",
    "🚗" to "🚗🚕🚙🚌🚎🚓🚑🚒🚐🚚🚛🚜🛵🚲✈🚀🛸🚁⛵🚤🚢🏠🏡🏢🏫🏥🏦🏨🏰🗼🗽⛪🕌⌚📱💻⌨🖥📷📸📹🎥📞☎📺📻⏰⏳💡🔦💸💵💰💳💎🔧🔨⚙🔮💈🔭🔬💊💉🚪🛏🚽🚿🛁🔑🎁🎈🎉🎊📚📖✏📌📎✂📏"
)

// pecah menjadi satu emoji utuh per item
private val parsed = categories.map { (icon, all) ->
    val it = BreakIterator.getCharacterInstance()
    it.setText(all)
    val list = mutableListOf<String>()
    var start = it.first()
    var end = it.next()
    while (end != BreakIterator.DONE) {
        list += all.substring(start, end)
        start = end
        end = it.next()
    }
    icon to list
}

// hapus satu karakter terakhir (emoji utuh dihitung satu)
fun dropLastEmoji(text: String): String {
    if (text.isEmpty()) return text
    val it = BreakIterator.getCharacterInstance()
    it.setText(text)
    return text.substring(0, it.preceding(text.length))
}

@Composable
fun EmojiPanel(onPick: (String) -> Unit, onDelete: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().height(290.dp).padding(top = 8.dp)
        .clip(RoundedCornerShape(20.dp)).background(Color.White)) {
        LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.weight(1f).padding(horizontal = 6.dp)) {
            items(parsed[tab].second) {
                Box(Modifier.height(46.dp).clickable { onPick(it) }, contentAlignment = Alignment.Center) {
                    Text(it, fontSize = 28.sp)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFFF3F6FB)).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            parsed.forEachIndexed { i, (icon, _) ->
                Box(
                    Modifier.weight(1f).height(38.dp).clip(CircleShape)
                        .background(if (tab == i) Color(0xFF0072FF).copy(alpha = 0.15f) else Color.Transparent)
                        .clickable { tab = i },
                    contentAlignment = Alignment.Center
                ) { Text(icon, fontSize = 20.sp) }
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
                Text("⌫", fontSize = 22.sp, color = Color(0xFF6B7280))
            }
        }
    }
}

// Ikon di dalam kolom pesan: wajah senyum, atau papan ketik saat panel terbuka
@Composable
fun EmojiToggleIcon(panelOpen: Boolean, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val line = Stroke(w * 0.08f, cap = StrokeCap.Round)
        if (panelOpen) {
            drawRoundRect(color, Offset(w * 0.06f, w * 0.2f), Size(w * 0.88f, w * 0.6f), CornerRadius(w * 0.12f), style = line)
            listOf(0.25f, 0.42f, 0.58f, 0.75f).forEach { drawCircle(color, w * 0.04f, Offset(w * it, w * 0.4f)) }
            drawLine(color, Offset(w * 0.3f, w * 0.64f), Offset(w * 0.7f, w * 0.64f), w * 0.08f, StrokeCap.Round)
        } else {
            drawCircle(color, w * 0.42f, Offset(w / 2, w / 2), style = line)
            drawCircle(color, w * 0.055f, Offset(w * 0.37f, w * 0.4f))
            drawCircle(color, w * 0.055f, Offset(w * 0.63f, w * 0.4f))
            drawArc(color, 20f, 140f, false, Offset(w * 0.28f, w * 0.3f), Size(w * 0.44f, w * 0.42f), style = line)
        }
    }
}
