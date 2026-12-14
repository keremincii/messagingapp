package com.keremincii.messagingapp.ui.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Content
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Ekranda gösterilecek, şifresi çözülmüş sohbet satırı. */
data class ChatRow(
    val userId: Long,
    val name: String,
    val online: Boolean,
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
    private val myId: Long,
) : ViewModel() {

    var rows by mutableStateOf<List<ChatRow>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var offline by mutableStateOf(false)
        private set

    init {
        // Ekran yerel veritabanını dinler; ağdan gelen her güncelleme
        // önce veritabanına yazıldığı için liste kendiliğinden yenilenir.
        viewModelScope.launch {
            repo.chats().map { list ->
                list.map { c ->
                    ChatRow(
                        userId = c.user.id,
                        name = c.user.name,
                        online = c.user.online,
                        lastText = runCatching { Content.preview(Content.decode(crypto.decrypt(c.last.body))) }.getOrDefault("🔒 Bu mesaj çözülemedi"),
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

    /** Ekran açılınca sunucuyla eşitle; internet yoksa yerel veri kalır. */
    fun refresh() {
        viewModelScope.launch { runSuspendCatching { repo.refreshChats() } }
    }
}
