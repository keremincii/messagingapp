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
import retrofit2.HttpException
import kotlin.coroutines.cancellation.CancellationException

// Kayıt ekranının durumu ve iş mantığı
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

    var registered by mutableStateOf(false) // true olunca ekran yönlendirir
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
                error = if (e is HttpException && e.code() == 409) "Bu isim zaten alınmış" // aynı isim var
                else "Sunucuya bağlanılamadı. İnternet bağlantını kontrol et."
            } finally {
                loading = false
            }
        }
    }
}
