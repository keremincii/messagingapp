package com.keremincii.messagingapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.keremincii.messagingapp.ui.chat.ChatScreen
import com.keremincii.messagingapp.ui.chat.ChatViewModel
import com.keremincii.messagingapp.ui.chats.ChatsScreen
import com.keremincii.messagingapp.ui.chats.ChatsViewModel
import com.keremincii.messagingapp.ui.chats.LocalAvatarLoader
import com.keremincii.messagingapp.ui.profile.ProfileScreen
import com.keremincii.messagingapp.ui.profile.ProfileViewModel
import com.keremincii.messagingapp.ui.register.RegisterScreen
import com.keremincii.messagingapp.ui.register.RegisterViewModel
import com.keremincii.messagingapp.ui.search.SearchScreen
import com.keremincii.messagingapp.ui.search.SearchViewModel
import com.keremincii.messagingapp.ui.stories.StoryScreen
import com.keremincii.messagingapp.ui.stories.StoryViewModel
import com.keremincii.messagingapp.ui.theme.MessagingAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MessagingApp

        setContent {
            MessagingAppTheme {
                val nav = rememberNavController()
                // Kayıtlıysa doğrudan sohbetlere, değilse kayıt ekranına.
                val start = if (app.session.isRegistered) "chats" else "register"

                // Ekranlar arası geçiş (Navigation)
                CompositionLocalProvider(LocalAvatarLoader provides app.repo::avatar) {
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
                                vm = vm { ChatsViewModel(app.repo, app.crypto, app.realtime, app.photos, app.session.userId) },
                                onOpenChat = { id -> nav.navigate("chat/$id") },
                                onNewChat = { nav.navigate("search") },
                                onProfile = { nav.navigate("profile") },
                                onOpenStory = { id -> nav.navigate("story/$id") },
                            )
                        }
                        composable("story/{userId}", arguments = listOf(navArgument("userId") { type = NavType.LongType })) { entry ->
                            val userId = entry.arguments!!.getLong("userId")
                            StoryScreen(
                                vm = vm { StoryViewModel(app.repo, app.crypto, userId, app.session.userId) },
                                onClose = { nav.popBackStack("chats", inclusive = false) },
                            )
                        }
                        composable("profile") {
                            ProfileScreen(
                                vm = vm { ProfileViewModel(app.api, app.repo, app.photos) },
                                onBack = { nav.popBackStack() },
                            )
                        }
                        composable("search") {
                            SearchScreen(
                                vm = vm { SearchViewModel(app.api) },
                                onBack = { nav.popBackStack() },
                                // Geri tuşu sohbet listesine dönsün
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
                                    ChatViewModel(app.repo, app.crypto, app.photos, app.recorder, app.player, app.realtime, app.session.userId, userId)
                                },
                                onBack = { nav.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ViewModel oluşturma kısayolu
@Composable
private inline fun <reified VM : ViewModel> vm(crossinline create: () -> VM): VM =
    viewModel(factory = viewModelFactory { initializer { create() } })
