package com.keremincii.messagingapp.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Fotoğrafı göndermeye hazırlar: küçültür ve şifreler. */
class Photos(private val resolver: ContentResolver) {

    // Fotoğrafı küçült (en uzun kenar maxSide) ve JPEG yap
    fun compress(uri: Uri, maxSide: Int = 1280): ByteArray {
        // 1) Önce sadece boyutunu oku (fotoğrafı belleğe yüklemeden).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }

        var sample = 1 // büyükse küçülterek oku
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("fotoğraf okunamadı")

        // 3) Tam boyuta ölçekle ve sıkıştır.
        val scale = maxSide.toFloat() / maxOf(decoded.width, decoded.height)
        val small = if (scale < 1f) {
            decoded.scale((decoded.width * scale).toInt(), (decoded.height * scale).toInt())
        } else decoded

        // Kamera fotoğrafı yan kaydedebilir, düzelt
        val degrees = resolver.openInputStream(uri)?.use { ExifInterface(it).rotation() } ?: 0f
        val bitmap = if (degrees == 0f) small else
            Bitmap.createBitmap(small, 0, 0, small.width, small.height, Matrix().apply { postRotate(degrees) }, true)
        if (uri.authority?.endsWith(".files") == true) resolver.delete(uri, null, null) // kameranın şifresiz kopyası kalmasın
        return ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it)
            it.toByteArray()
        }
    }

    private fun ExifInterface.rotation(): Float =
        when (getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }

    companion object {
        private const val IV_SIZE = 12   // GCM için önerilen nonce boyutu
        private const val TAG_BITS = 128
        private val random = SecureRandom()

        /** Her dosya için yeni, rastgele 256 bitlik anahtar. */
        fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)

        // AES-256-GCM ile şifrele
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
