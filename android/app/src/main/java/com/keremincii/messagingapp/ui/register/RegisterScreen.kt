package com.keremincii.messagingapp.ui.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Compose'da ekran = @Composable fonksiyon. Fonksiyon "ekran şöyle görünsün"
 * der; ViewModel'deki bir değer değişince Compose fonksiyonu yeniden çağırır
 * ve ekran kendiliğinden güncellenir.
 */
@Composable
fun RegisterScreen(vm: RegisterViewModel, onRegistered: () -> Unit) {
    // Kayıt bitince bir kere yönlendir. LaunchedEffect, yan etkileri (sayfa
    // değiştirmek gibi) çizim sırasında değil, kontrollü şekilde çalıştırır.
    LaunchedEffect(vm.registered) {
        if (vm.registered) onRegistered()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("MessagingApp", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text("Başlamak için bir isim seç", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(32.dp))

        OutlinedTextField(
            value = vm.name,
            onValueChange = vm::onNameChange,
            label = { Text("İsmin") },
            singleLine = true,
            isError = vm.error != null,
            supportingText = { vm.error?.let { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = vm::register,
            enabled = !vm.loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (vm.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text("Devam")
        }
    }
}
