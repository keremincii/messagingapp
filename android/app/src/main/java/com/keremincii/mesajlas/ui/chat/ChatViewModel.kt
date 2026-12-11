package com.keremincii.mesajlas.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.Api
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Message
import com.keremincii.mesajlas.data.Realtime
import com.keremincii.mesajlas.data.SendRequest
import com.keremincii.mesajlas.data.User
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
    private val api: Api,
    private val crypto: Crypto,
    private val realtime: Realtime,
    private val myId: Long,
    private val otherId: Long,
) : ViewModel() {

    var other by mutableStateOf<User?>(null)
        private set
    var bubbles by mutableStateOf<List<Bubble>>(emptyList())
        private set
    var input by mutableStateOf("")
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            try {
                other = api.user(otherId)
            } catch (e: Exception) {
                error = "Kullanıcı yüklenemedi: ${e.message}"
            }
        }
        // Bağlantı her (yeniden) kurulduğunda kaçırılan mesajları çek.
        viewModelScope.launch {
            realtime.connected.collect { if (it) sync() }
        }
        viewModelScope.launch {
            realtime.events.collect { ev ->
                when (ev.type) {
                    "message" -> ev.message?.takeIf { it.senderId == otherId }?.let {
                        append(listOf(it))
                        markRead()
                    }
                    // Karşı taraf mesajlarımı okudu: mavi tik.
                    "read" -> if (ev.userId == otherId) {
                        bubbles = bubbles.map { if (it.mine && it.id <= ev.upTo) it.copy(read = true) else it }
                    }
                    "presence" -> if (ev.userId == otherId) {
                        other = other?.copy(online = ev.online == true, lastSeen = ev.lastSeen ?: other?.lastSeen)
                    }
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
                val sent = api.send(
                    SendRequest(
                        receiverId = otherId,
                        bodyForReceiver = crypto.encrypt(text, receiver.publicKey),
                        bodyForSender = crypto.encrypt(text, crypto.publicKey),
                    )
                )
                input = ""
                append(listOf(sent))
                error = null
            } catch (e: Exception) {
                error = "Gönderilemedi: ${e.message}"
            } finally {
                sending = false
            }
        }
    }

    /** Elimdeki son mesajdan sonrakileri sunucudan çeker. */
    private suspend fun sync() {
        try {
            append(api.messages(otherId, after = bubbles.lastOrNull()?.id ?: 0))
            markRead()
        } catch (e: Exception) {
            error = "Mesajlar yüklenemedi: ${e.message}"
        }
    }

    private fun append(msgs: List<Message>) {
        val known = bubbles.mapTo(HashSet()) { it.id }
        val fresh = msgs.filter { it.id !in known }.map { m ->
            Bubble(
                id = m.id,
                text = runCatching { crypto.decrypt(m.body) }.getOrDefault("🔒 Bu mesaj çözülemedi"),
                mine = m.senderId == myId,
                time = m.createdAt,
                read = m.readAt != null,
            )
        }
        if (fresh.isNotEmpty()) bubbles = (bubbles + fresh).sortedBy { it.id }
    }

    /** Karşı tarafın bana attığı son mesaja kadar "okudum" de. */
    private fun markRead() {
        bubbles.lastOrNull { !it.mine }?.let { realtime.sendRead(otherId, it.id) }
    }
}
