package com.keremincii.messagingapp.ui.chat

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Content
import com.keremincii.messagingapp.data.Photos
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.SendRequest
import com.keremincii.messagingapp.data.VoicePlayer
import com.keremincii.messagingapp.data.VoiceRecorder
import com.keremincii.messagingapp.data.local.MessageEntity
import com.keremincii.messagingapp.data.local.UserEntity
import kotlinx.coroutines.Dispatchers
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext

/** Ekrandaki bir mesaj balonu (şifresi çözülmüş). */
data class Bubble(
    val id: Long,
    val content: Content,
    val mine: Boolean,
    val time: String,
    val read: Boolean,
    val deleted: Boolean,
    val reactions: List<String>, // en fazla iki: benim ve karşı tarafın
    val myReaction: String,
)

class ChatViewModel(
    private val repo: ChatRepository,
    private val crypto: Crypto,
    private val photos: Photos,
    private val recorder: VoiceRecorder,
    private val player: VoicePlayer,
    realtime: Realtime,
    private val myId: Long,
    private val otherId: Long,
) : ViewModel() {

    var other by mutableStateOf<UserEntity?>(null)
        private set
    // Compose state
    var bubbles by mutableStateOf<List<Bubble>>(emptyList())
        private set
    var input by mutableStateOf("")
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var typing by mutableStateOf(false) // karşı taraf yazıyor mu
        private set
    var replyingTo by mutableStateOf<Bubble?>(null) // yanıtlanan mesaj
        private set

    var recordingSeconds by mutableStateOf<Int?>(null) // null: kayıt yok
        private set
    var playingId by mutableStateOf<Long?>(null) // şu an çalan ses
        private set

    private var recordTimer: Job? = null
    private var playJob: Job? = null
    private val decrypted = HashMap<Long, Content>() // çözülmüş mesajlar önbelleği
    // Çözülmüş fotoğraflar: kaydırınca tekrar tekrar indirip çözmeyelim.
    private val images = HashMap<Long, ImageBitmap>()
    private var lastIncoming = 0L // karşı taraftan gelen son mesaj
    private var lastReadSent = 0L
    private var lastTypingSent = 0L

    init {
        repo.openPeer = otherId

        viewModelScope.launch { repo.user(otherId).collect { other = it } }
        viewModelScope.launch {
            repo.messages(otherId).collect { list ->
                bubbles = toBubbles(list)
                lastIncoming = list.lastOrNull { it.senderId == otherId }?.id ?: 0
                markRead()
            }
        }
        viewModelScope.launch { repo.typing.collect { typing = otherId in it } }
        viewModelScope.launch { // bağlanınca güncelle
            realtime.connected.collect { connected ->
                if (connected) runSuspendCatching {
                    repo.refreshUser(otherId)
                    repo.syncMessages(otherId)
                    // Çevrimdışıyken gönderilemeyen "okudum" bilgisini şimdi gönder.
                    lastReadSent = 0
                    markRead()
                }
            }
        }
    }

    // Mesajları çöz; tepkiler ayrı balon olmaz, ait oldukları mesaja eklenir
    private fun toBubbles(list: List<MessageEntity>): List<Bubble> {
        val contents = list.associate { m ->
            m.id to if (m.deleted) Content.Text(Content.DELETED) else decrypted.getOrPut(m.id) {
                runCatching { Content.decode(crypto.decrypt(m.body)) }
                    .getOrDefault(Content.Text("🔒 Bu mesaj çözülemedi"))
            }
        }
        val reactions = HashMap<Long, MutableMap<Long, String>>() // mesaj -> (kişi -> emoji)
        list.forEach { m ->
            val c = contents[m.id]
            if (c is Content.Reaction) reactions.getOrPut(c.to) { mutableMapOf() }[m.senderId] = c.emoji // son tepki geçerli
        }
        return list.filter { contents[it.id] !is Content.Reaction }.map { m ->
            Bubble(
                id = m.id,
                content = contents.getValue(m.id),
                mine = m.senderId == myId,
                time = m.createdAt,
                read = m.readAt != null,
                deleted = m.deleted,
                reactions = reactions[m.id]?.values?.filter { it.isNotEmpty() }.orEmpty(),
                myReaction = reactions[m.id]?.get(myId).orEmpty(),
            )
        }
    }

    // Yazarken en fazla 2 saniyede bir "yazıyor" haberi gönder
    fun onInputChange(value: String) {
        if (value != input && value.isNotBlank() && System.currentTimeMillis() - lastTypingSent > 2000) {
            lastTypingSent = System.currentTimeMillis()
            repo.sendTyping(otherId)
        }
        input = value
    }

    fun startReply(b: Bubble) {
        replyingTo = b
    }

    fun cancelReply() {
        replyingTo = null
    }

    // Tepki de şifreli bir mesajdır; aynı emojiye tekrar basınca geri alınır
    fun react(b: Bubble, emoji: String) {
        sendContent { Content.Reaction(if (b.myReaction == emoji) "" else emoji, b.id) }
    }

    // Herkesten sil
    fun delete(b: Bubble) {
        viewModelScope.launch {
            runSuspendCatching { repo.deleteMessage(b.id) }
                .onSuccess {
                    error = null
                    if (replyingTo?.id == b.id) replyingTo = null
                }
                .onFailure { error = "Silinemedi, internet bağlantını kontrol et." }
        }
    }

    // Mesaj gönder: alıcı ve kendim için iki kez şifrele
    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        val reply = replyingTo
        sendContent { if (reply == null) Content.Text(text) else Content.Reply(text, reply.id) }.invokeOnCompletion {
            if (error == null) {
                input = ""
                replyingTo = null
            }
        }
    }

    // Fotoğraf gönderme: küçült, AES ile şifrele, yükle, anahtarı mesajla gönder
    fun sendPhoto(uri: Uri) {
        sendContent {
            withContext(Dispatchers.Default) {
                val key = Photos.newKey()
                val sealed = Photos.seal(photos.compress(uri), key)
                Content.Image(repo.upload(sealed), key)
            }
        }
    }

    // Sesli mesaj: kaydı başlat
    fun startRecording() {
        if (sending || recordingSeconds != null) return
        stopPlaying()
        try {
            recorder.start()
        } catch (e: Exception) {
            recorder.cancel()
            error = "Mikrofon açılamadı."
            return
        }
        error = null
        recordingSeconds = 0
        recordTimer = viewModelScope.launch {
            while (true) {
                delay(1000)
                val s = (recordingSeconds ?: break) + 1
                recordingSeconds = s
                if (s >= MAX_VOICE_SECONDS) sendVoice()
            }
        }
    }

    fun cancelRecording() {
        recordTimer?.cancel()
        recordingSeconds = null
        recorder.cancel()
    }

    // Sesli mesaj gönderme: fotoğraf gibi AES ile şifrele, yükle, anahtarı mesajla gönder
    fun sendVoice() {
        val seconds = recordingSeconds ?: return
        if (seconds < 1) {
            cancelRecording()
            error = "Ses çok kısa."
            return
        }
        recordTimer?.cancel()
        recordingSeconds = null
        val audio = try {
            recorder.stop()
        } catch (e: Exception) {
            error = "Ses kaydedilemedi."
            return
        }
        sendContent {
            val key = Photos.newKey()
            val sealed = withContext(Dispatchers.Default) { Photos.seal(audio, key) }
            Content.Audio(repo.upload(sealed), key, seconds)
        }
    }

    // Sesi indir, çöz, çal (çalıyorsa durdur)
    fun togglePlay(audio: Content.Audio) {
        val wasPlaying = playingId == audio.id
        stopPlaying()
        if (wasPlaying) return
        playingId = audio.id
        playJob = viewModelScope.launch {
            try {
                val sealed = repo.attachment(audio.id)
                val data = withContext(Dispatchers.Default) { Photos.open(sealed, audio.key) }
                player.play(data) { playingId = null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                playingId = null
                error = "Ses açılamadı."
            }
        }
    }

    private fun stopPlaying() {
        playJob?.cancel()
        player.stop()
        playingId = null
    }

    // Mesaj neden İKİ kere şifreleniyor?
    private fun sendContent(build: suspend () -> Content) = viewModelScope.launch {
        val receiver = other ?: return@launch
        if (sending) return@launch
        sending = true
        try {
            val plain = Content.encode(build())
            repo.send(
                SendRequest(
                    receiverId = otherId,
                    bodyForReceiver = crypto.encrypt(plain, receiver.publicKey),
                    bodyForSender = crypto.encrypt(plain, crypto.publicKey),
                )
            )
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Gönderilemedi, internet bağlantını kontrol et."
        } finally {
            sending = false
        }
    }

    // Fotoğrafı çözüp göster
    suspend fun loadImage(img: Content.Image): ImageBitmap? {
        images[img.id]?.let { return it }
        return runSuspendCatching {
            repo.openPhoto(img)
        }.getOrNull()?.also { images[img.id] = it }
    }

    /** Karşı tarafın bana attığı son mesaja kadar "okudum" de. */
    private fun markRead() {
        if (lastIncoming <= lastReadSent) return
        lastReadSent = lastIncoming
        viewModelScope.launch { repo.markRead(otherId, lastIncoming) }
    }

    override fun onCleared() {
        cancelRecording()
        stopPlaying()
        if (repo.openPeer == otherId) repo.openPeer = null
    }

    private companion object {
        const val MAX_VOICE_SECONDS = 120
    }
}
