package com.keremincii.messagingapp.ui.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import com.keremincii.messagingapp.data.local.UserEntity
import kotlinx.coroutines.Dispatchers
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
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

    var recordingSeconds by mutableStateOf<Int?>(null) // null: kayıt yok
        private set
    var playingId by mutableStateOf<Long?>(null) // şu an çalan ses
        private set

    private var recordTimer: Job? = null
    private var playJob: Job? = null
    private val decrypted = HashMap<Long, Content>() // çözülmüş mesajlar önbelleği
    // Çözülmüş fotoğraflar: kaydırınca tekrar tekrar indirip çözmeyelim.
    private val images = HashMap<Long, ImageBitmap>()
    private var lastReadSent = 0L

    init {
        repo.openPeer = otherId

        viewModelScope.launch { repo.user(otherId).collect { other = it } }
        viewModelScope.launch {
            repo.messages(otherId).map { list ->
                list.map { m ->
                    Bubble(
                        id = m.id,
                        content = decrypted.getOrPut(m.id) {
                            runCatching { Content.decode(crypto.decrypt(m.body)) }
                                .getOrDefault(Content.Text("🔒 Bu mesaj çözülemedi"))
                        },
                        mine = m.senderId == myId,
                        time = m.createdAt,
                        read = m.readAt != null,
                    )
                }
            }.collect {
                bubbles = it
                markRead()
            }
        }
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

    fun onInputChange(value: String) {
        input = value
    }

    // Mesaj gönder: alıcı ve kendim için iki kez şifrele
    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        sendContent { Content.Text(text) }.invokeOnCompletion { if (error == null) input = "" }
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

    fun sendSticker(name: String) {
        sendContent { Content.Sticker(name) }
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
            val sealed = repo.attachment(img.id)
            withContext(Dispatchers.Default) {
                val jpeg = Photos.open(sealed, img.key)
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).asImageBitmap()
            }
        }.getOrNull()?.also { images[img.id] = it }
    }

    /** Karşı tarafın bana attığı son mesaja kadar "okudum" de. */
    private fun markRead() {
        val lastIncoming = bubbles.lastOrNull { !it.mine }?.id ?: return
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
