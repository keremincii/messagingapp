package com.keremincii.mesajlas.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ══ SUNUM 10: sealed interface ══
//    Content ya Text ya Image olabilir, başka bir şey olamaz.
//    'when' ile kontrol ederken derleyici her durumu ele aldık mı diye denetler.
/**
 * Bir mesajın şifrelenmeden önceki içeriği: düz yazı ya da fotoğraf.
 *
 * Fotoğrafın kendisi mesajın içinde değildir; sunucuya ayrı ve şifreli
 * yüklenir. Mesajın içinde sadece "hangi dosya" ve "onu açan anahtar" vardır.
 * Mesaj HPKE ile şifrelendiği için anahtarı sadece iki taraf görür.
 */
sealed interface Content {
    data class Text(val text: String) : Content

    @Serializable
    data class Image(
        val id: Long,
        @Serializable(Base64Bytes::class) val key: ByteArray,
    ) : Content

    companion object {
        // Yazı mesajları olduğu gibi gönderilir (eski mesajlar ve demo bot
        // da böyle). Fotoğraf mesajları klavyeyle yazılamayan bu karakterle
        // başlar, böylece ikisi karışmaz.
        private const val IMAGE_MARK = '\u0001'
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
