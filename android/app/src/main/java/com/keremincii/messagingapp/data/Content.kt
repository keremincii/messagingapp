package com.keremincii.messagingapp.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Mesaj içeriği: yazı (emoji dahil), fotoğraf, ses, yanıt ya da tepki
sealed interface Content {
    data class Text(val text: String) : Content

    @Serializable
    data class Image(
        val id: Long,
        @Serializable(Base64Bytes::class) val key: ByteArray,
    ) : Content

    @Serializable
    data class Audio(
        val id: Long,
        @Serializable(Base64Bytes::class) val key: ByteArray,
        val seconds: Int,
    ) : Content

    @Serializable
    data class Reply(val text: String, val to: Long) : Content // to: yanıtlanan mesaj

    @Serializable
    data class Reaction(val emoji: String, val to: Long) : Content // boş emoji: tepki geri alındı

    companion object {
        // Mesajın ilk karakteri türünü söyler (klavyeyle yazılamaz)
        private const val IMAGE_MARK = '\u0001'
        private const val AUDIO_MARK = '\u0002'
        private const val REPLY_MARK = '\u0004'
        private const val REACTION_MARK = '\u0005'
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> IMAGE_MARK + json.encodeToString(Image.serializer(), c)
            is Audio -> AUDIO_MARK + json.encodeToString(Audio.serializer(), c)
            is Reply -> REPLY_MARK + json.encodeToString(Reply.serializer(), c)
            is Reaction -> REACTION_MARK + json.encodeToString(Reaction.serializer(), c)
        }

        fun decode(s: String): Content = when (s.firstOrNull()) {
            IMAGE_MARK -> json.decodeFromString(Image.serializer(), s.drop(1))
            AUDIO_MARK -> json.decodeFromString(Audio.serializer(), s.drop(1))
            REPLY_MARK -> json.decodeFromString(Reply.serializer(), s.drop(1))
            REACTION_MARK -> json.decodeFromString(Reaction.serializer(), s.drop(1))
            else -> Text(s)
        }

        const val DELETED = "🚫 Bu mesaj silindi"

        /** Sohbet listesinde gösterilecek kısa metin. */
        fun preview(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> "📷 Fotoğraf"
            is Audio -> "🎤 Sesli mesaj"
            is Reply -> c.text
            is Reaction -> if (c.emoji.isEmpty()) "Tepkisini geri aldı" else "${c.emoji} tepkisini verdi"
        }
    }
}
