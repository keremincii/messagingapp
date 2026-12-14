package com.keremincii.messagingapp

import android.app.Application
import com.keremincii.messagingapp.data.Api
import com.keremincii.messagingapp.data.ChatRepository
import com.keremincii.messagingapp.data.Crypto
import com.keremincii.messagingapp.data.Photos
import com.keremincii.messagingapp.data.Realtime
import com.keremincii.messagingapp.data.Session
import com.keremincii.messagingapp.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

// Bağımlılıklar burada kurulur
/**
 * Uygulama açılınca bir kere oluşur. Bağımlılıkları (Api, Crypto, Session)
 * burada kurup ekranlara veriyoruz: elle dependency injection.
 */
class MessagingApp : Application() {

    lateinit var session: Session private set
    lateinit var crypto: Crypto private set
    lateinit var api: Api private set
    lateinit var http: OkHttpClient private set
    lateinit var realtime: Realtime private set
    lateinit var repo: ChatRepository private set
    lateinit var photos: Photos private set

    val json = Json { ignoreUnknownKeys = true }

    // Uygulama yaşadığı sürece yaşayan arka plan işleri (WebSocket olaylarını
    // veritabanına yazmak gibi). Bir ekran kapansa da durmaz.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        session = Session(this) // giriş token'ı burada saklanır
        crypto = Crypto(this) // ilk açılışta şifreleme anahtarı (keystore)

        // Her isteğe token'ı ekleyen interceptor.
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

        // Kayıtlıysa anlık bağlantıyı başlat (yeni kullanıcıda kayıttan sonra başlar).
        if (session.isRegistered) realtime.start()
    }
}
