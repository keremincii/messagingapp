package com.keremincii.messagingapp.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class StickerArt(val name: String, val emoji: String, val text: String, val color: Color)

// Sticker seti: uygulamanın içinde, mesajla sadece adı gider
private val STICKERS = listOf(
    StickerArt("selam", "👋", "Selam!", Color(0xFFFFE08A)),
    StickerArt("tamam", "👍", "Tamamdır", Color(0xFFB9E8C9)),
    StickerArt("komik", "😂", "Koptum", Color(0xFFFFD1A6)),
    StickerArt("kalp", "❤️", "Sevgiler", Color(0xFFFFC2CC)),
    StickerArt("kahve", "☕", "Kahve?", Color(0xFFE3CDB5)),
    StickerArt("ders", "📚", "Dersteyim", Color(0xFFBFD9F7)),
    StickerArt("yolda", "🏃", "Yoldayım", Color(0xFFD9CCF5)),
    StickerArt("kutlama", "🎉", "Tebrikler!", Color(0xFFFBC6E8)),
    StickerArt("uyku", "😴", "İyi geceler", Color(0xFFC3CBEA)),
)

@Composable
fun StickerView(name: String, modifier: Modifier = Modifier) {
    val s = STICKERS.find { it.name == name } ?: StickerArt(name, "❔", "Sticker", Color.LightGray) // yeni sürümün sticker'ı
    Column(
        modifier.size(112.dp).clip(RoundedCornerShape(28.dp)).background(s.color),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(s.emoji, fontSize = 48.sp)
        Text(s.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF222222))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerPicker(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(STICKERS, key = { it.name }) { s ->
                StickerView(s.name, Modifier.clickable { onPick(s.name) })
            }
        }
    }
}
