package com.keremincii.messagingapp.data

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.keremincii.messagingapp.data.local.ChatDao
import com.keremincii.messagingapp.data.local.ChatEntity
import com.keremincii.messagingapp.data.local.ChatWithLast
import com.keremincii.messagingapp.data.local.MessageEntity
import com.keremincii.messagingapp.data.local.UserEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.time.OffsetDateTime

// Çevrimdışı çalışma: her şey önce Room'a yazılır, ekranlar Room'u okur
class ChatRepository(
    private val api: Api,
    private val dao: ChatDao,
    private val realtime: Realtime,
    private val myId: () -> Long,
    private val scope: CoroutineScope,
    private val attachmentDir: File,
) {
    @Volatile var openPeer: Long? = null // şu an açık sohbet

    init {
        scope.launch { realtime.events.collect { runSuspendCatching { onEvent(it) } } }
        // Bağlantı her kurulduğunda sohbet listesini sunucuyla eşitle.
        scope.launch {
            realtime.connected.collect { connected ->
                if (connected) {
                    runSuspendCatching { refreshChats() }
                    runSuspendCatching { refreshStories() }
                } else dao.setAllOffline() // bağlantı yoksa herkes çevrimdışı
            }
        }
    }

    fun chats(): Flow<List<ChatWithLast>> = dao.chats()
    fun messages(peerId: Long): Flow<List<MessageEntity>> = dao.messages(peerId)
    fun user(peerId: Long): Flow<UserEntity?> = dao.user(peerId)

    suspend fun refreshChats() {
        val chats = api.chats()
        dao.saveChats(
            users = chats.map { it.user.toEntity() },
            lasts = chats.map { it.lastMessage.toEntity() },
            unread = chats.associate { it.user.id to it.unread },
        )
    }

    suspend fun refreshUser(peerId: Long) {
        dao.upsertUsers(listOf(api.user(peerId).toEntity()))
    }

    // Sohbet açılınca eşitleme: geçmişi 100'erli çekip Room'a yaz
    suspend fun syncMessages(peerId: Long) {
        var after = 0L
        do {
            val page = api.messages(peerId, after)
            save(page)
            after = page.lastOrNull()?.id ?: break
        } while (page.size == 100)
    }

    suspend fun send(req: SendRequest) {
        save(listOf(api.send(req)))
    }

    // Herkesten sil
    suspend fun deleteMessage(id: Long) {
        save(listOf(api.deleteMessage(id)))
    }

    // Yazıyor bilgisi: haber gelince ekle, 4 saniye yenisi gelmezse çıkar
    private val _typing = MutableStateFlow<Set<Long>>(emptySet())
    val typing: StateFlow<Set<Long>> = _typing
    private val typingTimers = HashMap<Long, Job>()

    fun sendTyping(peerId: Long) = realtime.sendTyping(peerId)

    private fun setTyping(peerId: Long, on: Boolean) {
        typingTimers.remove(peerId)?.cancel()
        _typing.update { if (on) it + peerId else it - peerId }
        if (on) typingTimers[peerId] = scope.launch {
            delay(4000)
            _typing.update { it - peerId }
        }
    }

    // Hikayeler (24 saatlik oldukları için Room'a yazılmaz)
    private val _stories = MutableStateFlow<List<Story>>(emptyList())
    val stories: StateFlow<List<Story>> = _stories

    suspend fun refreshStories() {
        _stories.value = api.stories()
    }

    suspend fun chatUsers(): List<UserEntity> = dao.chatUsers()

    suspend fun postStory(req: StoryRequest) {
        val resp = api.createStory(req)
        if (!resp.isSuccessful) throw HttpException(resp)
        refreshStories()
    }

    suspend fun deleteStory(id: Long) {
        val resp = api.deleteStory(id)
        if (!resp.isSuccessful) throw HttpException(resp)
        refreshStories()
    }

    /** Dosyayı yükler, sunucudaki numarasını döndürür. */
    suspend fun upload(data: ByteArray): Long {
        val id = api.upload(data.toRequestBody("application/octet-stream".toMediaType())).id
        withContext(Dispatchers.IO) {
            File(attachmentDir, id.toString()).writeBytes(data) // gönderen tekrar indirmesin
        }
        return id
    }

    // Dosyayı getir (önce telefondaki kopya)
    suspend fun attachment(id: Long): ByteArray = withContext(Dispatchers.IO) {
        val file = File(attachmentDir, id.toString())
        if (file.exists()) return@withContext file.readBytes()
        val data = api.attachment(id).use { it.bytes() }
        file.writeBytes(data)
        data
    }

    // Şifreli fotoğrafı indir ve çöz (mesaj ve hikaye)
    suspend fun openPhoto(img: Content.Image): ImageBitmap {
        val sealed = attachment(img.id)
        return withContext(Dispatchers.Default) {
            val jpeg = Photos.open(sealed, img.key)
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).asImageBitmap()
        }
    }

    // Profil fotoğrafı: herkese açık olduğu için şifresiz
    private val avatars = ConcurrentHashMap<Long, ImageBitmap>()
    suspend fun avatar(id: Long): ImageBitmap? = avatars[id] ?: runSuspendCatching {
        val jpeg = attachment(id)
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).asImageBitmap()
    }.getOrNull()?.also { avatars[id] = it }

    // Okundu bilgisi (mavi tik)
    suspend fun markRead(peerId: Long, upTo: Long) {
        realtime.sendRead(peerId, upTo)
        dao.clearUnread(peerId)
    }

    private suspend fun onEvent(ev: ServerEvent) {
        when (ev.type) {
            "message" -> {
                val m = ev.message ?: return
                val peer = m.peerFor(myId())
                // Daha önce hiç görmediğimiz biri yazdıysa bilgilerini çek.
                if (dao.userNow(peer) == null) refreshUser(peer)
                save(listOf(m))
                setTyping(peer, false) // mesaj geldi, artık yazmıyor
                if (m.senderId == peer && openPeer != peer) dao.incrementUnread(peer)
            }
            "update" -> save(listOf(ev.message ?: return)) // silinen mesaj
            "typing" -> setTyping(ev.userId, true)
            "story" -> refreshStories()
            "read" -> dao.markMineRead(ev.userId, ev.upTo, OffsetDateTime.now().toString())
            "presence" -> dao.setPresence(ev.userId, ev.online == true, ev.lastSeen)
        }
    }

    private suspend fun save(msgs: List<Message>) {
        dao.upsertMessages(msgs.map { it.toEntity() })
        // Sohbet listesinde görünsün (yoksa ekle, varsa sayacına dokunma).
        msgs.map { it.peerFor(myId()) }.distinct().forEach { dao.insertChatIfMissing(ChatEntity(it, 0)) }
    }

    private fun Message.peerFor(me: Long) = if (senderId == me) receiverId else senderId
    private fun Message.toEntity() =
        MessageEntity(id, peerFor(myId()), senderId, body, createdAt, readAt, deleted)
    private fun User.toEntity() = UserEntity(id, displayName, publicKey, online, lastSeen, status, avatarId)
}
