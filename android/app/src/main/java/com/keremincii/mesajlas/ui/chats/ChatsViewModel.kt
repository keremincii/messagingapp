package com.keremincii.mesajlas.ui.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.Api
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Realtime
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
    private val api: Api,
    private val crypto: Crypto,
    realtime: Realtime,
    private val myId: Long,
) : ViewModel() {

    init {
        // Yeni mesaj, okundu ya da çevrimiçi olayı gelince listeyi tazele.
        viewModelScope.launch {
            realtime.events.collect { refresh() }
        }
    }

    var rows by mutableStateOf<List<ChatRow>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        viewModelScope.launch {
            try {
                rows = api.chats().map { c ->
                    ChatRow(
                        userId = c.user.id,
                        name = c.user.displayName,
                        online = c.user.online,
                        lastText = decryptOrPlaceholder(c.lastMessage.body),
                        lastFromMe = c.lastMessage.senderId == myId,
                        lastRead = c.lastMessage.readAt != null,
                        time = c.lastMessage.createdAt,
                        unread = c.unread,
                    )
                }
                error = null
            } catch (e: Exception) {
                error = "Sohbetler yüklenemedi: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    // Mesaj başka bir anahtarla şifrelendiyse (ör. uygulama yeniden kuruldu)
    // çözülemez; uygulama çökmesin, kilit gösterelim.
    private fun decryptOrPlaceholder(body: ByteArray): String =
        runCatching { crypto.decrypt(body) }.getOrDefault("🔒 Bu mesaj çözülemedi")
}
