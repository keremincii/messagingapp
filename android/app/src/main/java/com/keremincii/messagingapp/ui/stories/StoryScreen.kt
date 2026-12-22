package com.keremincii.messagingapp.ui.stories

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.keremincii.messagingapp.ui.chats.Avatar
import com.keremincii.messagingapp.ui.formatTime
import kotlinx.coroutines.delay

// Hikaye ekranı: sağa dokun ileri, sola dokun geri, 5 saniyede kendisi geçer
@Composable
fun StoryScreen(vm: StoryViewModel, onClose: () -> Unit) {
    LaunchedEffect(vm.finished) { if (vm.finished) onClose() }
    val story = vm.stories.getOrNull(vm.index) ?: return
    val image = vm.image
    LaunchedEffect(image) {
        if (image != null) {
            delay(5000)
            vm.next()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures { if (it.x < size.width / 3) vm.previous() else vm.next() }
        },
    ) {
        if (image != null) Image(image, contentDescription = "Hikaye", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else if (vm.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
        vm.error?.let { Text(it, Modifier.align(Alignment.Center), color = Color.White) }

        Column(Modifier.safeDrawingPadding().padding(8.dp)) {
            // Kaçıncı hikayede olduğumuz
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                vm.stories.indices.forEach { i ->
                    Box(Modifier.weight(1f).height(3.dp).background(Color.White.copy(alpha = if (i <= vm.index) 1f else 0.35f)))
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(story.displayName, online = false, photoId = story.avatarId, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(if (vm.mine) "Hikayen" else story.displayName, color = Color.White)
                    Text(formatTime(story.createdAt), color = Color.White, style = MaterialTheme.typography.bodySmall)
                }
                if (vm.mine) IconButton(onClick = vm::delete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Hikayeyi sil", tint = Color.White)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Kapat", tint = Color.White)
                }
            }
        }
    }
}
