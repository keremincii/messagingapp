package com.keremincii.messagingapp.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Mesaj içeriği: yazı ya da fotoğraf
sealed interface Content {
    data class Text(val text: String) : Content

    @Serializable
    data class Image(
        val id: Long,
        @Serializable(Base64Bytes::class) val key: ByteArray,
    ) : Content

    companion object {
        private const val IMAGE_MARK = '\u0001' // fotoğraf mesajının işareti
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> IMAGE_MARK + json.encodeToString(Image.serializer(), c)
        }

        fun decode(s: String): Content =
            if (s.startsWith(IMAGE_MARK)) json.decodeFromString(Image.serializer(), s.substring(1))
            else Text(s)

        /** Sohbet listesinde gösterilecek kısa metin. */
        fun preview(c: Content): String = when (c) {
            is Text -> c.text
            is Image -> "📷 Fotoğraf"
        }
    }
}
