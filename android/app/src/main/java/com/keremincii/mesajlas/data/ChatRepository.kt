package com.keremincii.mesajlas.data

import com.keremincii.mesajlas.data.local.ChatDao
import com.keremincii.mesajlas.data.local.ChatEntity
import com.keremincii.mesajlas.data.local.ChatWithLast
import com.keremincii.mesajlas.data.local.MessageEntity
import com.keremincii.mesajlas.data.local.UserEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.OffsetDateTime

// ══ SUNUM 10: Çevrimdışı çalışma ══
//    Ağdan gelen HER ŞEY önce telefondaki Room veritabanına yazılır, ekranlar SADECE Room'u okur.
//    Bu yüzden internet yokken de eski mesajlar görünür.
/**
 * Verinin tek kaynağı (single source of truth): Room veritabanı.
 *
 * - Ekranlar SADECE veritabanını dinler (Flow).
 * - Ağdan (REST veya WebSocket) gelen her şey önce veritabanına yazılır,
 *   ekran da veritabanı değiştiği için kendiliğinden güncellenir.
 *
 * Böylece internet yokken de son bilinen veri gösterilir (offline-first).
 *
 * Bütün fonksiyonlar "main-safe": ana iş parçacığından çağrılabilir, dosya
 * ve ağ işlemleri kendi içinde arka plana geçer.
 */
class ChatRepository(
    private val api: Api,
    private val dao: ChatDao,
    private val realtime: Realtime,
    private val myId: () -> Long,
    scope: CoroutineScope,
    private val attachmentDir: File,
) {
    /** Şu an ekranda açık olan sohbet; o kişiden gelen mesaj okunmamış sayılmaz. */
    @Volatile var openPeer: Long? = null

    init {
        scope.launch { realtime.events.collect { runSuspendCatching { onEvent(it) } } }
        // Bağlantı her kurulduğunda sohbet listesini sunucuyla eşitle.
        scope.launch {
            realtime.connected.collect { connected ->
                // Bağlantı yokken kimin çevrimiçi olduğunu bilemeyiz: eski
                // "çevrimiçi" bilgisini gösterme.
                if (connected) runSuspendCatching { refreshChats() } else dao.setAllOffline()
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

    // ══ SUNUM 12: Sohbet açılınca eşitleme ══
    //    Sunucudaki mesajlar çekilip Room'a yazılır; zaten olanlar tekrar eklenmez (@Upsert).
    /**
     * Sohbetin bütün geçmişini sunucudan çekip yerele yazar. Zaten olan
     * mesajlar tekrar eklenmez (@Upsert: varsa güncelle, yoksa ekle).
     * Sunucu tek seferde en fazla 100 mesaj verdiği için sayfa sayfa ilerler.
     */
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

    /** Şifreli fotoğrafı yükler, sunucudaki numarasını döndürür. */
    suspend fun upload(sealed: ByteArray): Long {
        val id = api.upload(sealed.toRequestBody("application/octet-stream".toMediaType())).id
        withContext(Dispatchers.IO) {
            File(attachmentDir, id.toString()).writeBytes(sealed) // gönderen tekrar indirmesin
        }
        return id
    }

    /**
     * Şifreli fotoğrafı getirir: önce telefondaki kopyaya bakar, yoksa indirip
     * saklar. Diskte de şifreli durur; sadece ekrana çizilirken çözülür.
     */
    suspend fun attachment(id: Long): ByteArray = withContext(Dispatchers.IO) {
        val file = File(attachmentDir, id.toString())
        if (file.exists()) return@withContext file.readBytes()
        val data = api.attachment(id).use { it.bytes() }
        file.writeBytes(data)
        data
    }

    /** Karşı tarafa "okudum" de ve yereldeki okunmamış sayısını sıfırla. */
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
    private fun User.toEntity() = UserEntity(id, displayName, publicKey, online, lastSeen)
}
