package com.keremincii.messagingapp.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.emoji2.emojipicker.EmojiPickerView
import com.keremincii.messagingapp.ui.chats.Avatar
import com.keremincii.messagingapp.data.Content
import com.keremincii.messagingapp.ui.rememberPhotoPicker
import com.keremincii.messagingapp.ui.subtitle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.keremincii.messagingapp.ui.formatTime
import com.keremincii.messagingapp.ui.theme.Green
import com.keremincii.messagingapp.ui.theme.LocalChatPalette
import com.keremincii.messagingapp.ui.theme.TickBlue
import com.keremincii.messagingapp.ui.theme.appBarColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
// Composable ekran
fun ChatScreen(vm: ChatViewModel, onBack: () -> Unit) {
    val listState = rememberLazyListState()

    fun nameOf(b: Bubble) = if (b.mine) "Sen" else vm.other?.name.orEmpty()

    // Silmeden önce sor
    var deleting by remember { mutableStateOf<Bubble?>(null) }
    deleting?.let { b ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Mesaj herkesten silinsin mi?") },
            confirmButton = { TextButton(onClick = { deleting = null; vm.delete(b) }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Vazgeç") } },
        )
    }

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
                        if (user != null) Avatar(user.name, online = false, photoId = user.avatarId)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(user?.name ?: "…", style = MaterialTheme.typography.titleMedium)
                            if (user != null) Text(
                                if (vm.typing) "yazıyor…" else subtitle(user.online, user.lastSeen, user.status),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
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
                items(vm.bubbles, key = { it.id }) { b ->
                    // Yanıtsa alıntılanan mesajı bul
                    val quoted = (b.content as? Content.Reply)?.let { r -> vm.bubbles.find { it.id == r.to } }
                    BubbleItem(
                        b, vm::loadImage, vm.playingId, vm::togglePlay,
                        quote = quoted?.let { nameOf(it) to Content.preview(it.content) },
                        onReact = { vm.react(b, it) },
                        onReply = { vm.startReply(b) },
                        onDelete = { deleting = b },
                    )
                }
            }
            vm.error?.let {
                Text(it, Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error)
            }
            if (vm.sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            val pickPhoto = rememberPhotoPicker(vm::sendPhoto) // kamera ya da galeri
            var showEmojis by remember { mutableStateOf(false) }
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            val keyboardOpen = WindowInsets.isImeVisible
            LaunchedEffect(keyboardOpen) { if (keyboardOpen) showEmojis = false } // klavye açılınca emojileri kapat
            BackHandler(enabled = showEmojis) { showEmojis = false }

            // Yazı ve imlecin yeri
            var field by remember { mutableStateOf(TextFieldValue(vm.input, TextRange(vm.input.length))) }
            if (field.text != vm.input) field = TextFieldValue(vm.input, TextRange(vm.input.length))
            fun setField(value: TextFieldValue) {
                field = value
                vm.onInputChange(value.text)
            }

            // Mikrofon izni ilk kullanımda sorulur
            val context = LocalContext.current
            var micDenied by remember { mutableStateOf(false) }
            val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                micDenied = !granted
                if (granted) vm.startRecording()
            }
            if (micDenied) Text(
                "Sesli mesaj için ayarlardan mikrofon izni ver.",
                Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error,
            )

            vm.replyingTo?.let { ReplyBar(nameOf(it), Content.preview(it.content), onCancel = vm::cancelReply) }
            val seconds = vm.recordingSeconds
            if (seconds != null) RecordingBar(seconds, onCancel = vm::cancelRecording, onSend = vm::sendVoice)
            else InputBar(
                field = field,
                focus = focus,
                enabled = vm.other != null && !vm.sending,
                onChange = ::setField,
                onSend = vm::send,
                emojisOpen = showEmojis,
                onEmoji = {
                    showEmojis = !showEmojis
                    focus.requestFocus() // imleç hep görünsün
                    if (showEmojis) keyboard?.hide() else keyboard?.show()
                },
                onMic = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        micDenied = false
                        vm.startRecording()
                    } else askMic.launch(Manifest.permission.RECORD_AUDIO)
                },
                onAttach = pickPhoto,
            )
            if (showEmojis && seconds == null) EmojiPanel(onPick = { emoji ->
                // Emojiyi imlecin olduğu yere ekle
                val at = field.selection
                setField(TextFieldValue(field.text.replaceRange(at.min, at.max, emoji), TextRange(at.min + emoji.length)))
            })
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
private fun BubbleItem(
    b: Bubble,
    loadImage: suspend (Content.Image) -> ImageBitmap?,
    playingId: Long?,
    onPlay: (Content.Audio) -> Unit,
    quote: Pair<String, String>?,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val p = LocalChatPalette.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (b.mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onLongClick = { menu = !b.deleted }, onClick = {}) // basılı tutunca menü
                .background(if (b.mine) p.myBubble else p.theirBubble)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            MessageMenu(
                open = menu, mine = b.mine,
                onDismiss = { menu = false },
                onReact = { menu = false; onReact(it) },
                onReply = { menu = false; onReply() },
                onDelete = { menu = false; onDelete() },
            )
            when (val c = b.content) {
                is Content.Text -> Text(c.text, color = if (b.deleted) p.meta else p.bubbleText)
                is Content.Reply -> {
                    Quote(quote?.first ?: "Mesaj", quote?.second ?: "Bulunamadı")
                    Text(c.text, color = p.bubbleText)
                }
                is Content.Reaction -> {} // balon olmaz, mesajın altında görünür
                is Content.Image -> EncryptedImage(c, loadImage)
                is Content.Audio -> VoiceMessage(c, playing = playingId == c.id, onClick = { onPlay(c) })
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (b.reactions.isNotEmpty() && !b.deleted) Text(b.reactions.joinToString(""), Modifier.padding(end = 6.dp))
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

// Sesli mesaj balonu
@Composable
private fun VoiceMessage(audio: Content.Audio, playing: Boolean, onClick: () -> Unit) {
    val p = LocalChatPalette.current
    Row(Modifier.width(180.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClick) {
            Icon(
                if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Durdur" else "Dinle",
                tint = Green, modifier = Modifier.size(32.dp),
            )
        }
        Icon(Icons.Filled.Mic, contentDescription = null, tint = p.meta, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (playing) "Çalıyor…" else formatDuration(audio.seconds), color = p.bubbleText)
    }
}

private fun formatDuration(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

// Şifreli fotoğrafı indirip çözerek göster
@Composable
private fun EncryptedImage(img: Content.Image, load: suspend (Content.Image) -> ImageBitmap?) {
    val bitmap by produceState<ImageBitmap?>(null, img.id) { value = load(img) } // arka planda yükler
    val shape = RoundedCornerShape(8.dp)
    val bm = bitmap
    if (bm != null) {
        Image(
            bm, contentDescription = "Fotoğraf",
            modifier = Modifier.width(240.dp).aspectRatio(bm.width.toFloat() / bm.height).clip(shape),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            Modifier.size(240.dp, 180.dp).clip(shape).background(LocalChatPalette.current.background),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(Modifier.size(28.dp)) }
    }
}

// Kayıt sürerken yazı alanının yerine gelir
@Composable
private fun RecordingBar(seconds: Int, onCancel: () -> Unit, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel) {
            Icon(Icons.Filled.Delete, contentDescription = "Kaydı sil", tint = MaterialTheme.colorScheme.error)
        }
        Text("Kaydediliyor  ${formatDuration(seconds)}", Modifier.weight(1f), color = LocalChatPalette.current.bubbleText)
        FilledIconButton(
            onClick = onSend,
            shape = CircleShape,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Green),
        ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Sesi gönder", tint = Color.White) }
    }
}

// Emoji klavyesi (AndroidX'in hazır emoji listesi)
@Composable
private fun EmojiPanel(onPick: (String) -> Unit) {
    val pick by rememberUpdatedState(onPick)
    AndroidView(
        factory = { EmojiPickerView(it).apply { setOnEmojiPickedListener { e -> pick(e.emoji) } } },
        modifier = Modifier.fillMaxWidth().height(300.dp).navigationBarsPadding(),
    )
}

@Composable
private fun InputBar(
    field: TextFieldValue,
    focus: FocusRequester,
    enabled: Boolean,
    onChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    emojisOpen: Boolean,
    onEmoji: () -> Unit,
    onMic: () -> Unit,
) {
    val text = field.text
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onAttach, enabled = enabled) {
            Icon(Icons.Filled.Image, contentDescription = "Fotoğraf gönder", tint = LocalChatPalette.current.meta)
        }
        IconButton(onClick = onEmoji, enabled = enabled) {
            Icon(
                if (emojisOpen) Icons.Filled.Keyboard else Icons.Filled.EmojiEmotions,
                contentDescription = if (emojisOpen) "Klavye" else "Emoji",
                tint = LocalChatPalette.current.meta,
            )
        }
        TextField(
            value = field,
            onValueChange = onChange,
            keyboardOptions = KeyboardOptions(showKeyboardOnFocus = false), // klavye sadece dokununca açılsın
            placeholder = { Text("Mesaj") },
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).focusRequester(focus),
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
            onClick = if (text.isBlank()) onMic else onSend, // yazı yoksa mikrofon
            enabled = enabled,
            shape = CircleShape,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Green),
        ) {
            if (text.isBlank()) Icon(Icons.Filled.Mic, contentDescription = "Sesli mesaj", tint = Color.White)
            else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Gönder", tint = Color.White)
        }
    }
}
