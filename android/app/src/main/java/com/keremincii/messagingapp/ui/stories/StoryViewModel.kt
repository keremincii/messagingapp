package com.keremincii.messagingapp.ui.stories

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Content
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Story
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.launch

// Bir kişinin hikayelerini sırayla gösterir
class StoryViewModel(
    private val repo: ChatRepository,
    private val crypto: Crypto,
    userId: Long,
    myId: Long,
) : ViewModel() {

    val stories: List<Story> = repo.stories.value.filter { it.userId == userId }
    val mine = userId == myId

    var index by mutableIntStateOf(0)
        private set
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var finished by mutableStateOf(stories.isEmpty())
        private set

    init {
        load()
    }

    fun next() {
        if (index == stories.lastIndex) finished = true
        else {
            index++
            load()
        }
    }

    fun previous() {
        if (index == 0) return
        index--
        load()
    }

    fun delete() {
        val id = stories[index].id
        viewModelScope.launch {
            runSuspendCatching { repo.deleteStory(id) }
                .onSuccess { finished = true }
                .onFailure { error = "Silinemedi, internet bağlantını kontrol et." }
        }
    }

    // Anahtarı kendi anahtarımla çöz, fotoğrafı onunla aç
    private fun load() {
        val story = stories.getOrNull(index) ?: return
        image = null
        error = null
        viewModelScope.launch {
            val photo = runSuspendCatching { repo.openPhoto(Content.decode(crypto.decrypt(story.body)) as Content.Image) }
            if (stories[index].id != story.id) return@launch // bu arada başka hikayeye geçildi
            image = photo.getOrNull()
            if (image == null) error = "Hikaye açılamadı."
        }
    }
}
