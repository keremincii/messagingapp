package com.keremincii.messagingapp.ui.register

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.Api
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.RegisterRequest
import com.keremincii.messagingapp.data.Session
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ekranın durumunu tutar ve iş mantığını yapar. Ekran döndürülse bile
 * ViewModel yaşamaya devam eder, yazılan isim kaybolmaz.
 */
class RegisterViewModel(
    private val api: Api,
    private val crypto: Crypto,
    private val session: Session,
    private val realtime: Realtime,
) : ViewModel() {

    var name by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /**
     * Kayıt bitti mi? ViewModel ekrana "şimdi şu sayfaya git" diye komut
     * vermez (callback tutmak bellek sızıntısına yol açabilir); sadece durumu
     * söyler, ekran bu duruma bakıp yönlendirir (Android mimari kılavuzu:
     * olaylar durum olarak modellenir).
     */
    var registered by mutableStateOf(false)
        private set

    fun onNameChange(value: String) {
        name = value
        error = null
    }

    // Kayıt: şifre yok
    fun register() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            error = "İsim boş olamaz"
            return
        }
        loading = true
        viewModelScope.launch {
            try {
                val res = api.register(RegisterRequest(trimmed, crypto.publicKey))
                session.save(res.id, res.token)
                realtime.start()
                registered = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Sunucuya bağlanılamadı. İnternet bağlantını kontrol et."
            } finally {
                loading = false
            }
        }
    }
}
