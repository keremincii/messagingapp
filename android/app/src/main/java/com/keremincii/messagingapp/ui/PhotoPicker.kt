package com.keremincii.messagingapp.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

// Fotoğraf seçme: kamera ya da galeri. Dönen fonksiyon seçim menüsünü açar.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberPhotoPicker(onPhoto: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }

    // Kamera uygulaması fotoğrafı bu dosyaya yazar
    val cameraUri = remember {
        val file = File(context.cacheDir, "kamera/foto.jpg").also { it.parentFile?.mkdirs() }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) onPhoto(cameraUri)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPhoto(uri)
    }

    if (open) ModalBottomSheet(onDismissRequest = { open = false }) {
        ListItem(
            headlineContent = { Text("Kamera") },
            leadingContent = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
            modifier = Modifier.clickable {
                open = false
                try {
                    camera.launch(cameraUri)
                } catch (_: ActivityNotFoundException) { // telefonda kamera uygulaması yok
                }
            },
        )
        ListItem(
            headlineContent = { Text("Galeri") },
            leadingContent = { Icon(Icons.Filled.Image, contentDescription = null) },
            modifier = Modifier.navigationBarsPadding().clickable {
                open = false
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
    return { open = true }
}
