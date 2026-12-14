package com.keremincii.mesajlas.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Fotoğrafı göndermeye hazırlar: küçültür ve şifreler. */
class Photos(private val resolver: ContentResolver) {

    /**
     * Galeriden seçilen fotoğrafı en uzun kenarı [MAX_SIDE] piksel olacak
     * şekilde küçültüp JPEG yapar. 12 MP'lik bir fotoğraf ~10 MB yerine
     * ~200 KB olur.
     */
    fun compress(uri: Uri): ByteArray {
        // 1) Önce sadece boyutunu oku (fotoğrafı belleğe yüklemeden).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }

        // 2) Gereğinden büyükse 2'nin katlarıyla küçülterek oku (bellek dostu).
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("fotoğraf okunamadı")

        // 3) Tam boyuta ölçekle ve sıkıştır.
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            decoded.scale((decoded.width * scale).toInt(), (decoded.height * scale).toInt())
        } else decoded
        return ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it)
            it.toByteArray()
        }
    }

    companion object {
        private const val MAX_SIDE = 1280
        private const val IV_SIZE = 12   // GCM için önerilen nonce boyutu
        private const val TAG_BITS = 128
        private val random = SecureRandom()

        /** Her fotoğraf için yeni, rastgele 256 bitlik anahtar. */
        fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)

        // ══ SUNUM 09: AES-256-GCM ══
        //    iv (nonce): her şifrelemede yeni rastgele 12 bayt. Aynı anahtar + aynı iv asla tekrar kullanılmaz.
        //    GCM: veri yolda değiştirilirse çözme hata verir (bütünlük).
        /** AES-256-GCM ile şifreler. Çıktı: nonce + şifreli veri + doğrulama etiketi. */
        fun seal(data: ByteArray, key: ByteArray): ByteArray {
            val iv = ByteArray(IV_SIZE).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            return iv + cipher.doFinal(data)
        }

        /** [seal]'in tersi. Veri yolda değiştirildiyse hata fırlatır. */
        fun open(sealed: ByteArray, key: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, sealed, 0, IV_SIZE),
            )
            return cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE)
        }
    }
}
