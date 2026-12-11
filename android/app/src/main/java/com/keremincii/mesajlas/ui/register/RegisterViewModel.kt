package com.keremincii.mesajlas.ui.register

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.Api
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.RegisterRequest
import com.keremincii.mesajlas.data.Session
import kotlinx.coroutines.launch

/**
 * Ekranın durumunu tutar ve iş mantığını yapar. Ekran döndürülse bile
 * ViewModel yaşamaya devam eder, yazılan isim kaybolmaz.
 */
class RegisterViewModel(
    private val api: Api,
    private val crypto: Crypto,
    private val session: Session,
) : ViewModel() {

    var name by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun onNameChange(value: String) {
        name = value
        error = null
    }

    fun register(onDone: () -> Unit) {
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
                onDone()
            } catch (e: Exception) {
                error = "Sunucuya bağlanılamadı: ${e.message}"
            } finally {
                loading = false
            }
        }
    }
}
