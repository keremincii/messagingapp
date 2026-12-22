package com.keremincii.messagingapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremincii.messagingapp.ui.theme.LocalChatPalette

private val REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

// Mesaja basılı tutunca açılan menü: tepki, yanıtla, sil
@Composable
fun MessageMenu(
    open: Boolean,
    mine: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        Row(Modifier.padding(horizontal = 8.dp)) {
            REACTIONS.forEach { emoji ->
                Text(emoji, Modifier.clip(CircleShape).clickable { onReact(emoji) }.padding(8.dp), fontSize = 24.sp)
            }
        }
        DropdownMenuItem(
            text = { Text("Yanıtla") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = onReply,
        )
        if (mine) DropdownMenuItem(
            text = { Text("Herkesten sil") },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            onClick = onDelete,
        )
    }
}

// Alıntılanan mesaj (balonun içinde ve yazı alanının üstünde)
@Composable
fun Quote(name: String, text: String, modifier: Modifier = Modifier) {
    val p = LocalChatPalette.current
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).background(p.meta.copy(alpha = 0.15f)).padding(8.dp),
    ) {
        Text(name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(text, color = p.meta, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// Yanıt yazarken yazı alanının üstünde görünür
@Composable
fun ReplyBar(name: String, text: String, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Quote(name, text, Modifier.weight(1f))
        IconButton(onClick = onCancel) {
            Icon(Icons.Filled.Close, contentDescription = "Yanıtı iptal et", tint = LocalChatPalette.current.meta)
        }
    }
}
