package com.keremincii.messagingapp.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import kotlin.io.encoding.Base64

// Retrofit: sunucunun REST uçları
interface Api {
    @POST("register")
    suspend fun register(@Body req: RegisterRequest): RegisterResponse

    @GET("me")
    suspend fun me(): User

    @PUT("me")
    suspend fun updateMe(@Body req: ProfileRequest): User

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

    @DELETE("messages/{id}")
    suspend fun deleteMessage(@Path("id") id: Long): Message

    @GET("stories")
    suspend fun stories(): List<Story>

    @POST("stories")
    suspend fun createStory(@Body req: StoryRequest): Response<Unit>

    @DELETE("stories/{id}")
    suspend fun deleteStory(@Path("id") id: Long): Response<Unit>

    /** Dosyayı (şifreli fotoğraf/ses, profil fotoğrafı) ham bayt olarak yükler. */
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
    val status: String = "",
    @SerialName("avatar_id") val avatarId: Long? = null, // profil fotoğrafı
)

@Serializable
data class ProfileRequest(
    val status: String,
    @SerialName("avatar_id") val avatarId: Long?,
)

@Serializable
data class Message(
    val id: Long,
    @SerialName("sender_id") val senderId: Long,
    @SerialName("receiver_id") val receiverId: Long,
    @Serializable(Base64Bytes::class) val body: ByteArray,
    @SerialName("created_at") val createdAt: String,
    @SerialName("read_at") val readAt: String? = null,
    val deleted: Boolean = false, // herkesten silindi
)

@Serializable
data class Story(
    val id: Long,
    @SerialName("user_id") val userId: Long,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_id") val avatarId: Long? = null,
    @Serializable(Base64Bytes::class) val body: ByteArray, // fotoğrafın anahtarı, bana şifreli
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class StoryKey(
    @SerialName("user_id") val userId: Long,
    @Serializable(Base64Bytes::class) val body: ByteArray,
)

@Serializable
data class StoryRequest(
    @SerialName("attachment_id") val attachmentId: Long,
    val keys: List<StoryKey>,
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

// Base64 <-> ByteArray (şifreleme değil, JSON taşıma biçimi)
object Base64Bytes : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("Base64Bytes", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))
    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())
}
