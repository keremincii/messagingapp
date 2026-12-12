package com.keremincii.mesajlas.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.keremincii.mesajlas.ui.chats.Avatar
import com.keremincii.mesajlas.ui.formatLastSeen
import com.keremincii.mesajlas.ui.formatTime
import com.keremincii.mesajlas.ui.theme.Green
import com.keremincii.mesajlas.ui.theme.LocalChatPalette
import com.keremincii.mesajlas.ui.theme.TickBlue
import com.keremincii.mesajlas.ui.theme.appBarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel, onBack: () -> Unit) {
    val listState = rememberLazyListState()

    // Yeni mesaj gelince en alta kaydır.
    LaunchedEffect(vm.bubbles.size) {
        if (vm.bubbles.isNotEmpty()) listState.animateScrollToItem(vm.bubbles.lastIndex)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
                title = {
                    val user = vm.other
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (user != null) Avatar(user.name, online = false)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(user?.name ?: "…", style = MaterialTheme.typography.titleMedium)
                            if (user != null) Text(
                                if (user.online) "çevrimiçi" else formatLastSeen(user.lastSeen),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                colors = appBarColors(),
            )
        },
        containerColor = LocalChatPalette.current.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
            ) {
                item { E2ENotice() }
                items(vm.bubbles, key = { it.id }) { BubbleItem(it) }
            }
            vm.error?.let {
                Text(it, Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error)
            }
            InputBar(
                text = vm.input,
                enabled = vm.other != null && !vm.sending,
                onChange = vm::onInputChange,
                onSend = vm::send,
            )
        }
    }
}

@Composable
private fun E2ENotice() {
    val p = LocalChatPalette.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).background(p.notice).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, Modifier.size(14.dp), tint = p.meta)
            Spacer(Modifier.width(6.dp))
            Text("Mesajlar uçtan uca şifrelidir.", style = MaterialTheme.typography.bodySmall, color = p.meta)
        }
    }
}

@Composable
private fun BubbleItem(b: Bubble) {
    val p = LocalChatPalette.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (b.mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (b.mine) p.myBubble else p.theirBubble)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(b.text, color = p.bubbleText)
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(b.time), style = MaterialTheme.typography.labelSmall, color = p.meta)
                if (b.mine) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (b.read) Icons.Filled.DoneAll else Icons.Filled.Done,
                        contentDescription = if (b.read) "Okundu" else "Gönderildi",
                        tint = if (b.read) TickBlue else p.meta,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InputBar(text: String, enabled: Boolean, onChange: (String) -> Unit, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = text,
            onValueChange = onChange,
            placeholder = { Text("Mesaj") },
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)),
            maxLines = 4,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = LocalChatPalette.current.theirBubble,
                unfocusedContainerColor = LocalChatPalette.current.theirBubble,
            ),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = onSend,
            enabled = enabled && text.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Green),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Gönder", tint = Color.White)
        }
    }
}
