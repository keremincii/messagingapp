package com.keremincii.mesajlas.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Uygulamanın renkleri tek yerde. Ekranlar sabit renk yazmak yerine buradan okur;
// böylece açık/koyu tema değişince her ekran kendiliğinden uyum sağlar.

val Green = Color(0xFF25D366)       // gönder butonu, okunmamış rozeti
val TickBlue = Color(0xFF53BDEB)    // okundu tiki

private val LightColors = lightColorScheme(
    primary = Color(0xFF008069),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9FDD3),
    onPrimaryContainer = Color(0xFF0B3B2E),
    secondary = Green,
    onSecondary = Color.White,
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Color(0xFFF0F2F5),
    onSurfaceVariant = Color(0xFF667781),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF00A884),
    onPrimary = Color(0xFF0B141A),
    primaryContainer = Color(0xFF005C4B),
    onPrimaryContainer = Color(0xFFE9EDEF),
    secondary = Green,
    onSecondary = Color(0xFF0B141A),
    background = Color(0xFF111B21),
    onBackground = Color(0xFFE9EDEF),
    surface = Color(0xFF111B21),
    onSurface = Color(0xFFE9EDEF),
    surfaceVariant = Color(0xFF202C33),
    onSurfaceVariant = Color(0xFF8696A0),
)

/** Sohbet ekranına özel renkler (Material'da karşılığı olmayanlar). */
@Immutable
data class ChatPalette(
    val background: Color,
    val myBubble: Color,
    val theirBubble: Color,
    val bubbleText: Color,
    val meta: Color,       // saat, gri tik
    val notice: Color,     // "uçtan uca şifreli" kutusu
    val topBar: Color,
    val onTopBar: Color,
)

private val LightPalette = ChatPalette(
    background = Color(0xFFEFEAE2),
    myBubble = Color(0xFFD9FDD3),
    theirBubble = Color.White,
    bubbleText = Color(0xFF111B21),
    meta = Color(0xFF667781),
    notice = Color(0xFFFFEECD),
    topBar = Color(0xFF008069),
    onTopBar = Color.White,
)

private val DarkPalette = ChatPalette(
    background = Color(0xFF0B141A),
    myBubble = Color(0xFF005C4B),
    theirBubble = Color(0xFF202C33),
    bubbleText = Color(0xFFE9EDEF),
    meta = Color(0xFF8696A0),
    notice = Color(0xFF182229),
    topBar = Color(0xFF202C33),
    onTopBar = Color(0xFFE9EDEF),
)

// ══ SUNUM 27: CompositionLocal + karanlık mod ══
//    Renkler tek yerde; isSystemInDarkTheme() ile açık/koyu palet seçilir, alttaki her ekran okur.
// CompositionLocal: ağacın altındaki her Composable'ın parametre almadan
// erişebildiği değer. MaterialTheme.colorScheme de aynı yöntemle çalışır.
val LocalChatPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun MesajlasTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalChatPalette provides if (dark) DarkPalette else LightPalette) {
        MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
    }
}

/** Bütün ekranlardaki üst çubuk aynı görünsün. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun appBarColors(): TopAppBarColors {
    val p = LocalChatPalette.current
    return TopAppBarDefaults.topAppBarColors(
        containerColor = p.topBar,
        titleContentColor = p.onTopBar,
        navigationIconContentColor = p.onTopBar,
        actionIconContentColor = p.onTopBar,
    )
}
