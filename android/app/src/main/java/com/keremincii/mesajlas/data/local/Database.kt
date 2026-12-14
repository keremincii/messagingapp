package com.keremincii.mesajlas.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Telefondaki yerel veritabanı (Room = SQLite'ın üzerine kurulu kütüphane).
// İnternet yokken de sohbetler ve mesajlar buradan gösterilir.
// Mesaj içerikleri burada da ŞİFRELİ saklanır; ekrana gelirken çözülür.

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val publicKey: ByteArray,
    val online: Boolean,
    val lastSeen: String?,
)

@Entity(tableName = "messages", indices = [Index("peerId", "id")])
data class MessageEntity(
    @PrimaryKey val id: Long,
    val peerId: Long,      // sohbetteki karşı taraf (gönderen ya da alıcı)
    val senderId: Long,
    val body: ByteArray,   // bu cihazın açabileceği şifreli kopya
    val createdAt: String,
    val readAt: String?,
)

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val peerId: Long,
    val unread: Int,
    // Sunucudan bu id'ye kadarki geçmiş eksiksiz çekildi. Sohbet listesi
    // sadece son mesajı getirdiği için "yereldeki en büyük id" buna güvenilemez.
    val syncedUpTo: Long = 0,
)

/** Sohbet listesindeki bir satır: kişi + son mesaj + okunmamış sayısı. */
data class ChatWithLast(
    @Embedded val user: UserEntity,
    @Embedded(prefix = "m_") val last: MessageEntity,
    val unread: Int,
)

// ══ SUNUM 18: Room ══
//    @Entity = tablo, @Dao = sorgular, @Database = veritabanı. SQL'i Room derleme anında kontrol eder.
//    Flow döndüren sorgu: tablo değişince yeni sonucu kendiliğinden yayınlar.
@Dao
interface ChatDao {
    // Flow: tablo her değiştiğinde yeni listeyi kendiliğinden yayınlar.
    // Ekranlar bunu dinler; veriyi kim yazarsa yazsın ekran güncellenir.
    @Query(
        """
        SELECT u.*,
               m.id AS m_id, m.peerId AS m_peerId, m.senderId AS m_senderId,
               m.body AS m_body, m.createdAt AS m_createdAt, m.readAt AS m_readAt,
               c.unread
          FROM chats c
          JOIN users u ON u.id = c.peerId
          JOIN messages m ON m.id = (SELECT MAX(id) FROM messages WHERE peerId = c.peerId)
         ORDER BY m.id DESC
        """
    )
    fun chats(): Flow<List<ChatWithLast>>

    @Query("SELECT * FROM messages WHERE peerId = :peerId ORDER BY id")
    fun messages(peerId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM users WHERE id = :id")
    fun user(id: Long): Flow<UserEntity?>

    @Query("SELECT syncedUpTo FROM chats WHERE peerId = :peerId")
    suspend fun syncedUpTo(peerId: Long): Long?

    @Query("UPDATE chats SET syncedUpTo = :id WHERE peerId = :peerId")
    suspend fun setSyncedUpTo(peerId: Long, id: Long)

    @Query("UPDATE users SET online = 0")
    suspend fun setAllOffline()

    @Upsert suspend fun upsertUsers(users: List<UserEntity>)
    @Upsert suspend fun upsertMessages(messages: List<MessageEntity>)

    @Query("UPDATE chats SET unread = :unread WHERE peerId = :peerId")
    suspend fun setUnread(peerId: Long, unread: Int)

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun userNow(id: Long): UserEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChatIfMissing(chat: ChatEntity)

    @Query("UPDATE chats SET unread = unread + 1 WHERE peerId = :peerId")
    suspend fun incrementUnread(peerId: Long)

    @Query("UPDATE chats SET unread = 0 WHERE peerId = :peerId")
    suspend fun clearUnread(peerId: Long)

    /** Karşı taraf mesajlarımı upTo'ya kadar okudu: mavi tik. */
    @Query("UPDATE messages SET readAt = :at WHERE peerId = :peerId AND senderId != peerId AND id <= :upTo AND readAt IS NULL")
    suspend fun markMineRead(peerId: Long, upTo: Long, at: String)

    @Query("UPDATE users SET online = :online, lastSeen = COALESCE(:lastSeen, lastSeen) WHERE id = :id")
    suspend fun setPresence(id: Long, online: Boolean, lastSeen: String?)

    /** Sunucudaki sohbet listesini yerel kopyaya yazar (eşitleme bilgisine dokunmadan). */
    @Transaction
    suspend fun saveChats(users: List<UserEntity>, lasts: List<MessageEntity>, unread: Map<Long, Int>) {
        upsertUsers(users)
        upsertMessages(lasts)
        unread.forEach { (peer, n) ->
            insertChatIfMissing(ChatEntity(peer, n))
            setUnread(peer, n)
        }
    }
}

@Database(
    entities = [UserEntity::class, MessageEntity::class, ChatEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        // Yerel veritabanı sunucunun bir önbelleği: şema değişince silip
        // yeniden kurmak güvenli, her şey sunucudan tekrar çekilir.
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "mesajlas.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
