package com.keremincii.mesajlas.ui.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.ChatRepository
import com.keremincii.mesajlas.data.Content
import com.keremincii.mesajlas.data.Photos
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Realtime
import com.keremincii.mesajlas.data.SendRequest
import com.keremincii.mesajlas.data.local.UserEntity
import kotlinx.coroutines.Dispatchers
import com.keremincii.mesajlas.data.runSuspendCatching
import kotlinx.coroutines.flow.flowOn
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
    realtime: Realtime,
    private val myId: Long,
    private val otherId: Long,
) : ViewModel() {

    var other by mutableStateOf<UserEntity?>(null)
        private set
    // ══ SUNUM 22: Compose state ══
    //    mutableStateOf: değer değişince bu değeri kullanan Composable'lar yeniden çizilir (recomposition).
    //    'by': property delegate. private set: sadece ViewModel değiştirebilir.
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
    private val decrypted = HashMap<Long, Content>()
    // Çözülmüş fotoğraflar: kaydırınca tekrar tekrar indirip çözmeyelim.
    private val images = HashMap<Long, ImageBitmap>()
    private var lastReadSent = 0L

    init {
        repo.openPeer = otherId

        viewModelScope.launch { repo.user(otherId).collect { other = it } }
        viewModelScope.launch {
            // Şifre çözme arka planda (Dispatchers.Default), sonuç UI'da.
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
            }.flowOn(Dispatchers.Default).collect {
                bubbles = it
                markRead()
            }
        }
        // Bağlantı her (yeniden) kurulduğunda: kişinin güncel bilgisi + kaçırılan mesajlar.
        viewModelScope.launch {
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

    /**
     * Mesaj iki kere şifrelenir: alıcının public key'iyle (o okusun) ve
     * benim public key'imle (geçmişte ben de okuyabileyim). Sunucu ikisini
     * de açamaz.
     */
    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        sendContent { Content.Text(text) }.invokeOnCompletion { if (error == null) input = "" }
    }

    // ══ SUNUM 08: Fotoğraf gönderme (hibrit şifreleme) ══
    //    Fotoğraf rastgele AES anahtarıyla bir kez şifrelenip yüklenir.
    //    Mesajın içine sadece 'dosya no + anahtar' konur, o da HPKE ile şifrelenir.
    /**
     * Fotoğraf gönderimi:
     * 1) küçült, 2) rastgele anahtarla AES-GCM ile şifrele, 3) sunucuya yükle,
     * 4) "dosya no + anahtar" bilgisini normal mesaj gibi HPKE ile şifreleyip gönder.
     */
    fun sendPhoto(uri: Uri) {
        sendContent {
            withContext(Dispatchers.Default) {
                val key = Photos.newKey()
                val sealed = Photos.seal(photos.compress(uri), key)
                Content.Image(repo.upload(sealed), key)
            }
        }
    }

    // ══ SUNUM 07: Mesaj neden İKİ kere şifreleniyor? ══
    //    bodyForReceiver: alıcının anahtarıyla, o okusun.
    //    bodyForSender: benim anahtarımla, ben de geçmişte okuyabileyim. Sunucu ikisini de açamaz.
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

    /** Fotoğrafı (gerekirse indirip) çözer ve ekrana çizilebilir hale getirir. */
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
        if (repo.openPeer == otherId) repo.openPeer = null
    }
}
