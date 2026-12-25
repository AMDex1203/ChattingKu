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
    Column(Modifier.fillMaxWidth().height(261.dp).padding(top = 8.dp)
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
                androidx.compose.material3.Icon(Fa.Backspace, "Hapus", Modifier.size(22.dp), Color(0xFF6B7280))
            }
        }
    }
}

// Ikon di dalam kolom pesan: wajah senyum, atau papan ketik saat panel terbuka
@Composable
fun EmojiToggleIcon(panelOpen: Boolean, color: Color) {
    androidx.compose.material3.Icon(if (panelOpen) Fa.Keyboard else Fa.Smile, null, Modifier.size(24.dp), color)
}
