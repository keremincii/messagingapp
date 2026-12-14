package com.keremincii.messagingapp.data

import android.content.Context
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager

// Uçtan uca şifreleme: HPKE, gizli anahtar Keystore'da
class Crypto(context: Context) {

    private val keyset = run {
        HybridConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, "e2e_keyset", "crypto_prefs")
            .withKeyTemplate(KeyTemplates.get("DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM"))
            .withMasterKeyUri("android-keystore://messagingapp_master_key")
            .build()
            .keysetHandle
    }

    private val decrypter: HybridDecrypt =
        keyset.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)

    /** Sunucuya gönderilecek public key (secret içermez). */
    val publicKey: ByteArray =
        TinkProtoKeysetFormat.serializeKeysetWithoutSecret(keyset.publicKeysetHandle)

    /** [recipientPublicKey] sahibinin açabileceği şekilde şifreler. */
    fun encrypt(text: String, recipientPublicKey: ByteArray): ByteArray {
        val handle = TinkProtoKeysetFormat.parseKeysetWithoutSecret(recipientPublicKey)
        val encrypter = handle.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
        return encrypter.encrypt(text.encodeToByteArray(), CONTEXT)
    }

    /** Bize (kendi public key'imizle) şifrelenmiş veriyi açar. */
    fun decrypt(cipher: ByteArray): String =
        decrypter.decrypt(cipher, CONTEXT).decodeToString()

    private companion object {
        val CONTEXT = "messagingapp-v1".encodeToByteArray() // şifreleme bağlam etiketi
    }
}
