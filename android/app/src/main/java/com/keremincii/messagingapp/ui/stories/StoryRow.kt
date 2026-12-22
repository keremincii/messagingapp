package com.keremincii.messagingapp.ui.stories

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.keremincii.messagingapp.data.Story
import com.keremincii.messagingapp.ui.chats.Avatar
import com.keremincii.messagingapp.ui.theme.Green

// Sohbet listesinin üstündeki hikayeler (her kişi bir kez)
@Composable
fun StoryRow(stories: List<Story>, myId: Long, sending: Boolean, onAdd: () -> Unit, onOpen: (userId: Long) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            StoryItem("Hikaye ekle", onClick = { if (!sending) onAdd() }) {
                if (sending) CircularProgressIndicator(Modifier.size(28.dp))
                else Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = Green, modifier = Modifier.size(28.dp))
            }
        }
        items(stories.distinctBy { it.userId }.sortedByDescending { it.userId == myId }, key = { it.userId }) { s ->
            StoryItem(if (s.userId == myId) "Hikayen" else s.displayName, onClick = { onOpen(s.userId) }) {
                Avatar(s.displayName, online = false, photoId = s.avatarId)
            }
        }
    }
}

@Composable
private fun StoryItem(label: String, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Column(Modifier.width(76.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(62.dp).border(2.dp, Green, CircleShape).padding(4.dp).clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) { picture() }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
