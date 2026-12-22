package com.keremincii.messagingapp.data.local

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

// Telefondaki veritabanı (Room), mesajlar burada da şifreli

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val publicKey: ByteArray,
    val online: Boolean,
    val lastSeen: String?,
    val status: String,
    val avatarId: Long?,   // profil fotoğrafı
)

@Entity(tableName = "messages", indices = [Index("peerId", "id")])
data class MessageEntity(
    @PrimaryKey val id: Long,
    val peerId: Long,      // sohbetteki karşı taraf (gönderen ya da alıcı)
    val senderId: Long,
    val body: ByteArray,   // bu cihazın açabileceği şifreli kopya
    val createdAt: String,
    val readAt: String?,
    val deleted: Boolean,
)

@Entity(tableName = "chats")
data class ChatEntity(
    @PrimaryKey val peerId: Long,
    val unread: Int,
)

// Sohbet listesi satırı
data class ChatWithLast(
    @Embedded val user: UserEntity,
    @Embedded(prefix = "m_") val last: MessageEntity,
    val unread: Int,
)

// Room
@Dao
interface ChatDao {
    // Flow: tablo değişince ekran kendiliğinden güncellenir
    @Query(
        """
        SELECT u.*,
               m.id AS m_id, m.peerId AS m_peerId, m.senderId AS m_senderId,
               m.body AS m_body, m.createdAt AS m_createdAt, m.readAt AS m_readAt, m.deleted AS m_deleted,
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


    // Sohbet ettiğim kişiler (hikayemi görebilecekler)
    @Query("SELECT u.* FROM users u JOIN chats c ON c.peerId = u.id")
    suspend fun chatUsers(): List<UserEntity>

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

    // Sohbet listesini kaydet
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
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        // Şema değişince sil-kur (veri sunucudan tekrar gelir)
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "messagingapp.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
