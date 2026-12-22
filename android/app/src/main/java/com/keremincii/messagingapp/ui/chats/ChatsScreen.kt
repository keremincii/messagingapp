package com.keremincii.messagingapp.ui.chats

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.keremincii.messagingapp.ui.formatTime
import com.keremincii.messagingapp.ui.rememberPhotoPicker
import com.keremincii.messagingapp.ui.stories.StoryRow
import com.keremincii.messagingapp.ui.theme.Green
import com.keremincii.messagingapp.ui.theme.TickBlue
import com.keremincii.messagingapp.ui.theme.appBarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    vm: ChatsViewModel,
    onOpenChat: (userId: Long) -> Unit,
    onNewChat: () -> Unit,
    onProfile: () -> Unit,
    onOpenStory: (userId: Long) -> Unit,
) {
    val pickStory = rememberPhotoPicker(vm::addStory)
    // Ekran her göründüğünde (ör. sohbetten geri dönünce) listeyi yenile.
    LaunchedEffect(Unit) { vm.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MessagingApp", fontWeight = FontWeight.SemiBold)
                        // Bağlantı yokken yerel kopya gösteriliyor, kullanıcı bilsin.
                        if (vm.offline) Text("Bağlanıyor…", style = MaterialTheme.typography.bodySmall)
                    }
                },
                actions = {
                    IconButton(onClick = onProfile) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = "Profilim")
                    }
                },
                colors = appBarColors(),
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewChat, containerColor = Green) {
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Yeni sohbet", tint = Color.White)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            StoryRow(vm.stories, vm.myId, vm.sendingStory, onAdd = pickStory, onOpen = onOpenStory)
            vm.error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
            HorizontalDivider()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    vm.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    vm.rows.isEmpty() -> Text(
                        "Henüz sohbet yok.\nSağ alttaki butona basıp birini bul.",
                        Modifier.align(Alignment.Center),
                    )
                    else -> LazyColumn { // sadece görünen satırları çizer
                        items(vm.rows, key = { it.userId }) { row ->
                            ChatRowItem(row, typing = row.userId in vm.typing, onClick = { onOpenChat(row.userId) })
                            HorizontalDivider(Modifier.padding(start = 80.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatRowItem(row: ChatRow, typing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(row.name, row.online, row.avatarId)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.name, Modifier.weight(1f),
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formatTime(row.time),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.unread > 0) Green else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.lastFromMe && !typing) {
                    Icon(
                        if (row.lastRead) Icons.Filled.DoneAll else Icons.Filled.Done,
                        contentDescription = null,
                        tint = if (row.lastRead) TickBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    if (typing) "yazıyor…" else row.lastText, Modifier.weight(1f),
                    color = if (typing) Green else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (row.unread > 0) UnreadBadge(row.unread)
            }
        }
    }
}

// Avatar fotoğrafını yükleyen fonksiyon (MainActivity verir)
val LocalAvatarLoader = staticCompositionLocalOf<suspend (Long) -> ImageBitmap?> { { null } }

// Profil fotoğrafı, yoksa ismin baş harfi
@Composable
fun Avatar(name: String, online: Boolean, photoId: Long?, size: Dp = 52.dp) {
    val load = LocalAvatarLoader.current
    val photo by produceState<ImageBitmap?>(null, photoId) { value = photoId?.let { load(it) } }
    Box {
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            val bm = photo
            if (bm != null) Image(bm, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        if (online) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface).padding(2.dp).clip(CircleShape).background(Green),
            )
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    Box(
        Modifier.padding(start = 8.dp).size(22.dp).clip(CircleShape).background(Green),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            color = Color.White, style = MaterialTheme.typography.labelSmall,
        )
    }
}
