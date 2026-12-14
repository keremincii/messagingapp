package com.keremincii.mesajlas.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.Api
import com.keremincii.mesajlas.data.User
import com.keremincii.mesajlas.data.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchViewModel(private val api: Api) : ViewModel() {

    var query by mutableStateOf("")
        private set
    var results by mutableStateOf<List<User>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var searchJob: Job? = null

    // ══ SUNUM 23: Debounce ══
    //    Her harfte istek atılmaz: 300 ms beklenir, yeni harf gelirse önceki iş iptal edilir (Job.cancel).
    /**
     * Her harfte sunucuya istek atmamak için "debounce": yazmayı 300 ms
     * bırakınca ara. Yeni harf gelirse önceki bekleyen arama iptal edilir.
     */
    fun onQueryChange(value: String) {
        query = value
        searchJob?.cancel()
        if (value.isBlank()) {
            results = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            runSuspendCatching { api.searchUsers(value.trim()) }
                .onSuccess { results = it; error = null }
                .onFailure { error = "Arama başarısız. İnternet bağlantını kontrol et." }
        }
    }
}
