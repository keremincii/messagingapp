package com.keremincii.mesajlas.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import kotlin.io.encoding.Base64

// ══ SUNUM 08: Retrofit ══
//    Sadece arayüz yazılır (@GET, @POST), kodu Retrofit üretir. suspend: beklerken ekran donmaz.
//    Base64Bytes (aşağıda): Base64 şifreleme DEĞİL, şifreli baytları JSON'da taşıma biçimi.
/** Go sunucusunun REST uçları. Retrofit bu arayüzün kodunu kendisi üretir. */
interface Api {
    @POST("register")
    suspend fun register(@Body req: RegisterRequest): RegisterResponse

    @GET("me")
    suspend fun me(): User

    @GET("users/{id}")
    suspend fun user(@Path("id") id: Long): User

    @GET("users")
    suspend fun searchUsers(@Query("q") q: String): List<User>

    @GET("chats")
    suspend fun chats(): List<Chat>

    @GET("messages")
    suspend fun messages(@Query("with") with: Long, @Query("after") after: Long = 0): List<Message>

    @POST("messages")
    suspend fun send(@Body req: SendRequest): Message

    /** Şifrelenmiş fotoğrafı ham bayt olarak yükler. */
    @POST("attachments")
    suspend fun upload(@Body data: RequestBody): Uploaded

    @GET("attachments/{id}")
    suspend fun attachment(@Path("id") id: Long): ResponseBody
}

@Serializable
data class Uploaded(val id: Long)

// --- JSON modelleri (Go'daki struct'ların aynısı) ---

@Serializable
data class RegisterRequest(
    @SerialName("display_name") val displayName: String,
    @SerialName("public_key") @Serializable(Base64Bytes::class) val publicKey: ByteArray,
)

@Serializable
data class RegisterResponse(val id: Long, val token: String)

@Serializable
data class User(
    val id: Long,
    @SerialName("display_name") val displayName: String,
    @SerialName("public_key") @Serializable(Base64Bytes::class) val publicKey: ByteArray,
    val online: Boolean = false,
    @SerialName("last_seen") val lastSeen: String? = null,
)

@Serializable
data class Message(
    val id: Long,
    @SerialName("sender_id") val senderId: Long,
    @SerialName("receiver_id") val receiverId: Long,
    @Serializable(Base64Bytes::class) val body: ByteArray,
    @SerialName("created_at") val createdAt: String,
    @SerialName("read_at") val readAt: String? = null,
)

@Serializable
data class Chat(
    val user: User,
    @SerialName("last_message") val lastMessage: Message,
    val unread: Int,
)

@Serializable
data class SendRequest(
    @SerialName("receiver_id") val receiverId: Long,
    @SerialName("body_for_receiver") @Serializable(Base64Bytes::class) val bodyForReceiver: ByteArray,
    @SerialName("body_for_sender") @Serializable(Base64Bytes::class) val bodyForSender: ByteArray,
)

/**
 * Go, []byte alanlarını JSON'da Base64 metin olarak yazar.
 * kotlinx.serialization ise ByteArray'i varsayılan olarak sayı dizisi yapar.
 * Bu serializer iki tarafı uyumlu hale getirir.
 */
object Base64Bytes : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("Base64Bytes", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))
    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())
}
