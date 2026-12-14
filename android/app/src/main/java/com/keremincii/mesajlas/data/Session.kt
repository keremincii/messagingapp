package com.keremincii.mesajlas.data

import android.content.Context
import androidx.core.content.edit

// ══ SUNUM 20: Oturum ══
//    Kullanıcı adı / şifre yok. Kayıtta sunucunun verdiği token burada saklanır.
/** Kayıttan dönen id ve token'ı telefonda saklar. */
class Session(context: Context) {

    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    val userId: Long get() = prefs.getLong("user_id", 0)
    val token: String? get() = prefs.getString("token", null)
    val isRegistered: Boolean get() = token != null

    fun save(userId: Long, token: String) = prefs.edit {
        putLong("user_id", userId)
        putString("token", token)
    }
}
