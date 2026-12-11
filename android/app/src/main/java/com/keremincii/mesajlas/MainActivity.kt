package com.keremincii.mesajlas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.keremincii.mesajlas.ui.register.RegisterScreen
import com.keremincii.mesajlas.ui.register.RegisterViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MesajlasApp

        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    val nav = rememberNavController()
                    // Kayıtlıysa doğrudan sohbetlere, değilse kayıt ekranına.
                    val start = if (app.session.isRegistered) "chats" else "register"

                    NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
                        composable("register") {
                            val vm = viewModel<RegisterViewModel>(factory = viewModelFactory {
                                initializer { RegisterViewModel(app.api, app.crypto, app.session) }
                            })
                            RegisterScreen(vm, onRegistered = {
                                nav.navigate("chats") { popUpTo("register") { inclusive = true } }
                            })
                        }
                        composable("chats") {
                            // Bir sonraki adımda gerçek sohbet listesi gelecek.
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Kayıt tamam! Kullanıcı id: ${app.session.userId}")
                            }
                        }
                    }
                }
            }
        }
    }
}
