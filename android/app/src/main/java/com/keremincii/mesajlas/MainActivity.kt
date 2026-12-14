package com.keremincii.mesajlas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.keremincii.mesajlas.ui.chat.ChatScreen
import com.keremincii.mesajlas.ui.chat.ChatViewModel
import com.keremincii.mesajlas.ui.chats.ChatsScreen
import com.keremincii.mesajlas.ui.chats.ChatsViewModel
import com.keremincii.mesajlas.ui.register.RegisterScreen
import com.keremincii.mesajlas.ui.register.RegisterViewModel
import com.keremincii.mesajlas.ui.search.SearchScreen
import com.keremincii.mesajlas.ui.search.SearchViewModel
import com.keremincii.mesajlas.ui.theme.MesajlasTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MesajlasApp

        setContent {
            MesajlasTheme {
                val nav = rememberNavController()
                // Kayıtlıysa doğrudan sohbetlere, değilse kayıt ekranına.
                val start = if (app.session.isRegistered) "chats" else "register"

                // ══ SUNUM 04: Ekranlar arası geçiş (Navigation Compose) ══
                //    Her composable("route") bir ekran. chat/{userId}: parametreli route.
                // Ekranlar arası geçiş haritası. Her composable(...) bir "route".
                NavHost(nav, startDestination = start) {
                    composable("register") {
                        Box(Modifier.safeDrawingPadding()) {
                            RegisterScreen(
                                vm = vm { RegisterViewModel(app.api, app.crypto, app.session, app.realtime) },
                                onRegistered = {
                                    nav.navigate("chats") { popUpTo("register") { inclusive = true } }
                                },
                            )
                        }
                    }
                    composable("chats") {
                        // Kayıtlı kullanıcı buraya ilk geldiğinde anlık bağlantıyı aç.
                        ChatsScreen(
                            vm = vm { ChatsViewModel(app.repo, app.crypto, app.realtime, app.session.userId) },
                            onOpenChat = { id -> nav.navigate("chat/$id") },
                            onNewChat = { nav.navigate("search") },
                        )
                    }
                    composable("search") {
                        SearchScreen(
                            vm = vm { SearchViewModel(app.api) },
                            onBack = { nav.popBackStack() },
                            // Kişi seçilince arama ekranını yığından çıkar: geri tuşu sohbet listesine dönsün.
                            onPick = { id -> nav.navigate("chat/$id") { popUpTo("chats") } },
                        )
                    }
                    composable(
                        "chat/{userId}",
                        arguments = listOf(navArgument("userId") { type = NavType.LongType }),
                    ) { entry ->
                        val userId = entry.arguments!!.getLong("userId")
                        ChatScreen(
                            vm = vm {
                                ChatViewModel(app.repo, app.crypto, app.photos, app.realtime, app.session.userId, userId)
                            },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}

/** ViewModel'i parametreleriyle oluşturan kısayol (elle dependency injection). */
@Composable
// ══ SUNUM 05: ViewModel oluşturma ══
//    viewModel(): ekran döndürülünce aynı ViewModel'i geri verir, veri kaybolmaz.
//    reified: generic tipi çalışma anında kullanabilmek için (inline gerekir).
private inline fun <reified VM : ViewModel> vm(crossinline create: () -> VM): VM =
    viewModel(factory = viewModelFactory { initializer { create() } })
