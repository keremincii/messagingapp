package com.keremincii.mesajlas.ui.chats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keremincii.mesajlas.data.ChatRepository
import com.keremincii.mesajlas.data.Content
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Realtime
import com.keremincii.mesajlas.data.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Ekranda gösterilecek, şifresi çözülmüş sohbet satırı. */
data class ChatRow(
    val userId: Long,
    val name: String,
    val online: Boolean,
    val lastText: String,
    val lastFromMe: Boolean,
    val lastRead: Boolean,
    val time: String,
    val unread: Int,
)

class ChatsViewModel(
    private val repo: ChatRepository,
    private val crypto: Crypto,
    realtime: Realtime,
    private val myId: Long,
) : ViewModel() {

    var rows by mutableStateOf<List<ChatRow>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var offline by mutableStateOf(false)
        private set

    init {
        // Ekran yerel veritabanını dinler; ağdan gelen her güncelleme
        // önce veritabanına yazıldığı için liste kendiliğinden yenilenir.
        viewModelScope.launch {
            // ══ SUNUM 21: Flow + flowOn ══
            //    map içindeki şifre çözme arka planda (Dispatchers.Default), collect UI'da. Ekran donmaz.
            // Şifre çözme CPU işi: ana iş parçacığını (UI) meşgul etmesin diye
            // map arka planda (Dispatchers.Default) çalışır, sonuç UI'da toplanır.
            repo.chats().map { list ->
                list.map { c ->
                    ChatRow(
                        userId = c.user.id,
                        name = c.user.name,
                        online = c.user.online,
                        lastText = runCatching { Content.preview(Content.decode(crypto.decrypt(c.last.body))) }.getOrDefault("🔒 Bu mesaj çözülemedi"),
                        lastFromMe = c.last.senderId == myId,
                        lastRead = c.last.readAt != null,
                        time = c.last.createdAt,
                        unread = c.unread,
                    )
                }
            }.flowOn(Dispatchers.Default).collect {
                rows = it
                loading = false
            }
        }
        viewModelScope.launch {
            realtime.connected.collect { offline = !it }
        }
    }

    /** Ekran açılınca sunucuyla eşitle; internet yoksa yerel veri kalır. */
    fun refresh() {
        viewModelScope.launch { runSuspendCatching { repo.refreshChats() } }
    }
}
