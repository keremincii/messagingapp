package com.keremincii.messagingapp.ui.chats

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Content
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Photos
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.Story
import com.keremincii.messagingapp.data.StoryKey
import com.keremincii.messagingapp.data.StoryRequest
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ekranda gösterilecek, şifresi çözülmüş sohbet satırı. */
data class ChatRow(
    val userId: Long,
    val name: String,
    val online: Boolean,
    val avatarId: Long?,
    val lastText: String,
    val lastFromMe: Boolean,
    val lastRead: Boolean,
    val time: String,
    val unread: Int,
)

class ChatsViewModel(
    private val repo: ChatRepository,
    private val crypto: Crypto,
    realtime: Realtime,
    private val photos: Photos,
    val myId: Long,
) : ViewModel() {

    var rows by mutableStateOf<List<ChatRow>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var offline by mutableStateOf(false)
        private set

    var typing by mutableStateOf<Set<Long>>(emptySet()) // şu an yazanlar
        private set
    var stories by mutableStateOf<List<Story>>(emptyList())
        private set
    var sendingStory by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch { repo.typing.collect { typing = it } }
        viewModelScope.launch { repo.stories.collect { stories = it } }
        viewModelScope.launch { // Room'u dinle
            repo.chats().map { list ->
                list.map { c ->
                    ChatRow(
                        userId = c.user.id,
                        name = c.user.name,
                        online = c.user.online,
                        avatarId = c.user.avatarId,
                        lastText = if (c.last.deleted) Content.DELETED else runCatching { Content.preview(Content.decode(crypto.decrypt(c.last.body))) }.getOrDefault("🔒 Bu mesaj çözülemedi"),
                        lastFromMe = c.last.senderId == myId,
                        lastRead = c.last.readAt != null,
                        time = c.last.createdAt,
                        unread = c.unread,
                    )
                }
            }.collect {
                rows = it
                loading = false
            }
        }
        viewModelScope.launch {
            realtime.connected.collect { offline = !it }
        }
    }

    // Sunucuyla eşitle
    fun refresh() {
        viewModelScope.launch { runSuspendCatching { repo.refreshChats() } }
        viewModelScope.launch { runSuspendCatching { repo.refreshStories() } }
    }

    // Hikaye: fotoğrafı bir kez şifrele, anahtarını her kişi için ayrı şifrele
    fun addStory(uri: Uri) {
        if (sendingStory) return
        sendingStory = true
        error = null
        viewModelScope.launch {
            runSuspendCatching {
                withContext(Dispatchers.Default) {
                    val key = Photos.newKey()
                    val photoId = repo.upload(Photos.seal(photos.compress(uri), key))
                    val plain = Content.encode(Content.Image(photoId, key))
                    val keys = repo.chatUsers().map { StoryKey(it.id, crypto.encrypt(plain, it.publicKey)) } +
                        StoryKey(myId, crypto.encrypt(plain, crypto.publicKey)) // ben de göreyim
                    repo.postStory(StoryRequest(photoId, keys))
                }
            }.onFailure { error = "Hikaye paylaşılamadı, internet bağlantını kontrol et." }
            sendingStory = false
        }
    }
}
