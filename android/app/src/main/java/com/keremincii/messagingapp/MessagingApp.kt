package com.keremincii.messagingapp

import android.app.Application
import com.keremincii.messagingapp.data.Api
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Photos
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.Session
import com.keremincii.messagingapp.data.VoicePlayer
import com.keremincii.messagingapp.data.VoiceRecorder
import com.keremincii.messagingapp.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

// Bağımlılıklar burada kurulur (uygulama açılınca ilk çalışan sınıf)
class MessagingApp : Application() {

    lateinit var session: Session private set
    lateinit var crypto: Crypto private set
    lateinit var api: Api private set
    lateinit var http: OkHttpClient private set
    lateinit var realtime: Realtime private set
    lateinit var repo: ChatRepository private set
    lateinit var photos: Photos private set
    lateinit var recorder: VoiceRecorder private set
    lateinit var player: VoicePlayer private set

    val json = Json { ignoreUnknownKeys = true }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO) // arka plan işleri, ekran kapansa da sürer

    override fun onCreate() {
        super.onCreate()
        session = Session(this) // giriş token'ı burada saklanır
        crypto = Crypto(this) // ilk açılışta şifreleme anahtarı (keystore)

        http = OkHttpClient.Builder()
            .addInterceptor { chain -> // her isteğe token ekler
                val token = session.token
                val req = if (token == null) chain.request() else
                    chain.request().newBuilder().header("Authorization", "Bearer $token").build()
                chain.proceed(req)
            }
            .build()

        api = Retrofit.Builder() // sunucuya REST istekleri
            .baseUrl(BuildConfig.BASE_URL)
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(Api::class.java)

        realtime = Realtime(http, json, BuildConfig.BASE_URL) // anlık mesaj (WebSocket)

        repo = ChatRepository(
            api = api,
            dao = AppDatabase.create(this).chatDao(), // telefondaki veritabanı (Room)
            realtime = realtime,
            myId = { session.userId },
            scope = appScope,
            attachmentDir = filesDir.resolve("attachments").apply { mkdirs() },
        )
        photos = Photos(contentResolver) // fotoğraf küçültme + şifreleme
        recorder = VoiceRecorder(this) // sesli mesaj kaydı
        player = VoicePlayer(cacheDir) // sesli mesaj çalma

        if (session.isRegistered) realtime.start() // kayıtlıysa anlık bağlantıyı aç
    }
}
