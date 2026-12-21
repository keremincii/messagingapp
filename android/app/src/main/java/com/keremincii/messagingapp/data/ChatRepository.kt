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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.time.OffsetDateTime

// Çevrimdışı çalışma: her şey önce Room'a yazılır, ekranlar Room'u okur
class ChatRepository(
    private val api: Api,
    private val dao: ChatDao,
    private val realtime: Realtime,
    private val myId: () -> Long,
    scope: CoroutineScope,
    private val attachmentDir: File,
) {
    @Volatile var openPeer: Long? = null // şu an açık sohbet

    init {
        scope.launch { realtime.events.collect { runSuspendCatching { onEvent(it) } } }
        // Bağlantı her kurulduğunda sohbet listesini sunucuyla eşitle.
        scope.launch {
            realtime.connected.collect { connected ->
                if (connected) runSuspendCatching { refreshChats() } else dao.setAllOffline() // bağlantı yoksa herkes çevrimdışı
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
                if (m.senderId == peer && openPeer != peer) dao.incrementUnread(peer)
            }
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
        MessageEntity(id, peerFor(myId()), senderId, body, createdAt, readAt)
    private fun User.toEntity() = UserEntity(id, displayName, publicKey, online, lastSeen, status, avatarId)
}
