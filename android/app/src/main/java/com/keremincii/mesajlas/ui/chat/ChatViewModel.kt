package com.keremincii.mesajlas.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.ChatRepository
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Realtime
import com.keremincii.mesajlas.data.SendRequest
import com.keremincii.mesajlas.data.local.UserEntity
import kotlinx.coroutines.launch

/** Ekrandaki bir mesaj balonu (şifresi çözülmüş). */
data class Bubble(
    val id: Long,
    val text: String,
    val mine: Boolean,
    val time: String,
    val read: Boolean,
)

class ChatViewModel(
    private val repo: ChatRepository,
    private val crypto: Crypto,
    realtime: Realtime,
    private val myId: Long,
    private val otherId: Long,
) : ViewModel() {

    var other by mutableStateOf<UserEntity?>(null)
        private set
    var bubbles by mutableStateOf<List<Bubble>>(emptyList())
        private set
    var input by mutableStateOf("")
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // Her mesajı bir kez çöz, sonra hatırla (liste her güncellendiğinde
    // bütün mesajları baştan çözmeyelim).
    private val decrypted = HashMap<Long, String>()
    private var lastReadSent = 0L

    init {
        repo.openPeer = otherId

        viewModelScope.launch { repo.user(otherId).collect { other = it } }
        viewModelScope.launch {
            repo.messages(otherId).collect { list ->
                bubbles = list.map { m ->
                    Bubble(
                        id = m.id,
                        text = decrypted.getOrPut(m.id) {
                            runCatching { crypto.decrypt(m.body) }.getOrDefault("🔒 Bu mesaj çözülemedi")
                        },
                        mine = m.senderId == myId,
                        time = m.createdAt,
                        read = m.readAt != null,
                    )
                }
                markRead()
            }
        }
        // Bağlantı her (yeniden) kurulduğunda: kişinin güncel bilgisi + kaçırılan mesajlar.
        viewModelScope.launch {
            realtime.connected.collect { connected ->
                if (connected) runCatching {
                    repo.refreshUser(otherId)
                    repo.syncMessages(otherId)
                    // Çevrimdışıyken gönderilemeyen "okudum" bilgisini şimdi gönder.
                    lastReadSent = 0
                    markRead()
                }
            }
        }
    }

    fun onInputChange(value: String) {
        input = value
    }

    /**
     * Mesaj iki kere şifrelenir: alıcının public key'iyle (o okusun) ve
     * benim public key'imle (geçmişte ben de okuyabileyim). Sunucu ikisini
     * de açamaz.
     */
    fun send() {
        val text = input.trim()
        val receiver = other ?: return
        if (text.isEmpty() || sending) return
        sending = true
        viewModelScope.launch {
            try {
                repo.send(
                    SendRequest(
                        receiverId = otherId,
                        bodyForReceiver = crypto.encrypt(text, receiver.publicKey),
                        bodyForSender = crypto.encrypt(text, crypto.publicKey),
                    )
                )
                input = ""
                error = null
            } catch (e: Exception) {
                error = "Gönderilemedi, internet bağlantını kontrol et."
            } finally {
                sending = false
            }
        }
    }

    /** Karşı tarafın bana attığı son mesaja kadar "okudum" de. */
    private fun markRead() {
        val lastIncoming = bubbles.lastOrNull { !it.mine }?.id ?: return
        if (lastIncoming <= lastReadSent) return
        lastReadSent = lastIncoming
        viewModelScope.launch { repo.markRead(otherId, lastIncoming) }
    }

    override fun onCleared() {
        if (repo.openPeer == otherId) repo.openPeer = null
    }
}
