package com.keremincii.messagingapp.ui.profile

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.messagingapp.data.Api
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Photos
import com.keremincii.messagingapp.data.ProfileRequest
import com.keremincii.messagingapp.data.User
import com.keremincii.messagingapp.data.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Profilim: fotoğraf ve durum yazısı
class ProfileViewModel(
    private val api: Api,
    private val repo: ChatRepository,
    private val photos: Photos,
) : ViewModel() {

    var me by mutableStateOf<User?>(null)
        private set
    var status by mutableStateOf("")
        private set
    var loading by mutableStateOf(true)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    init {
        run("Profil yüklenemedi, internet bağlantını kontrol et.") {
            me = api.me().also { status = it.status }
        }
    }

    fun onStatusChange(value: String) {
        status = value.take(100)
        message = null
    }

    fun saveStatus() = run("Kaydedilemedi, internet bağlantını kontrol et.") {
        me = api.updateMe(ProfileRequest(status.trim(), me?.avatarId))
        message = "Kaydedildi"
    }

    // Profil fotoğrafı: küçült, yükle, numarasını profile yaz
    fun changePhoto(uri: Uri) = run("Fotoğraf yüklenemedi, internet bağlantını kontrol et.") {
        val jpeg = withContext(Dispatchers.Default) { photos.compress(uri, maxSide = 512) }
        me = api.updateMe(ProfileRequest(me?.status.orEmpty(), repo.upload(jpeg)))
        message = "Fotoğraf güncellendi"
    }

    private fun run(errorText: String, work: suspend () -> Unit) {
        viewModelScope.launch {
            loading = true
            message = null
            runSuspendCatching { work() }.onFailure { message = errorText }
            loading = false
        }
    }
}
