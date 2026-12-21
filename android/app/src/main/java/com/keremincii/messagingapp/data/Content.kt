package com.keremincii.messagingapp.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Mesaj içeriği: yazı, fotoğraf, ses ya da sticker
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

    data class Sticker(val name: String) : Content // resim değil, sadece adı gider

    companion object {
        // Mesajın ilk karakteri türünü söyler (klavyeyle yazılamaz)
        private const val IMAGE_MARK = '\u0001'
        private const val AUDIO_MARK = '\u0002'
        private const val STICKER_MARK = '\u0003'
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> IMAGE_MARK + json.encodeToString(Image.serializer(), c)
            is Audio -> AUDIO_MARK + json.encodeToString(Audio.serializer(), c)
            is Sticker -> STICKER_MARK + c.name
        }

        fun decode(s: String): Content = when (s.firstOrNull()) {
            IMAGE_MARK -> json.decodeFromString(Image.serializer(), s.drop(1))
            AUDIO_MARK -> json.decodeFromString(Audio.serializer(), s.drop(1))
            STICKER_MARK -> Sticker(s.drop(1))
            else -> Text(s)
        }

        /** Sohbet listesinde gösterilecek kısa metin. */
        fun preview(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> "📷 Fotoğraf"
            is Audio -> "🎤 Sesli mesaj"
            is Sticker -> "Sticker"
        }
    }
}
