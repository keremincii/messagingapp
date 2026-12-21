package com.keremincii.messagingapp.ui

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val hourFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

// Saat/tarih biçimi (bugünse saat)
fun formatTime(iso: String): String {
    val t = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
    return if (t.toLocalDate() == LocalDate.now()) t.format(hourFmt) else t.format(dayFmt)
}

/** "son görülme bugün 14:32" gibi. */
fun formatLastSeen(iso: String?): String =
    if (iso == null) "çevrimdışı" else "son görülme ${formatTime(iso)}"

/** İsmin altındaki satır: "çevrimiçi · Derste" */
fun subtitle(online: Boolean, lastSeen: String?, status: String): String =
    listOf(if (online) "çevrimiçi" else formatLastSeen(lastSeen), status).filter { it.isNotBlank() }.joinToString(" · ")
