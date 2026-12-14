package com.keremincii.mesajlas

import android.app.Application
import com.keremincii.mesajlas.data.Api
import com.keremincii.mesajlas.data.ChatRepository
import com.keremincii.mesajlas.data.Crypto
import com.keremincii.mesajlas.data.Photos
import com.keremincii.mesajlas.data.Realtime
import com.keremincii.mesajlas.data.Session
import com.keremincii.mesajlas.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

// ══ SUNUM 01: Bağımlılıklar burada kurulur ══
//    Api, Crypto, Room, WebSocket BİR KEZ oluşturulur, ekranlara verilir (elle dependency injection).
//    Interceptor: her isteğe 'Authorization: Bearer <token>' otomatik eklenir.
/**
 * Uygulama açılınca bir kere oluşur. Bağımlılıkları (Api, Crypto, Session)
 * burada kurup ekranlara veriyoruz: elle dependency injection.
 */
class MesajlasApp : Application() {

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
        session = Session(this)
        crypto = Crypto(this)

        // Her isteğe token'ı ekleyen interceptor.
        http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val token = session.token
                val req = if (token == null) chain.request() else
                    chain.request().newBuilder().header("Authorization", "Bearer $token").build()
                chain.proceed(req)
            }
            .build()

        api = Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(Api::class.java)

        realtime = Realtime(http, json, BuildConfig.BASE_URL)

        repo = ChatRepository(
            api = api,
            dao = AppDatabase.create(this).chatDao(),
            realtime = realtime,
            myId = { session.userId },
            scope = appScope,
            attachmentDir = filesDir.resolve("attachments").apply { mkdirs() },
        )
        photos = Photos(contentResolver)

        // Kayıtlıysa anlık bağlantıyı başlat (yeni kullanıcıda kayıttan sonra başlar).
        if (session.isRegistered) realtime.start()
    }
}
