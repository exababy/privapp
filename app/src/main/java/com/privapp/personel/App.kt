package com.privapp.personel

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.privapp.personel.data.ApiRunner
import com.privapp.personel.data.Db
import com.privapp.personel.data.DriveClient
import com.privapp.personel.data.PersonRepository
import com.privapp.personel.data.SettingsStore
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application(), ImageLoaderFactory {
    lateinit var settings: SettingsStore
        private set
    lateinit var db: Db
        private set
    lateinit var repo: PersonRepository
        private set
    lateinit var drive: DriveClient
        private set
    lateinit var api: ApiRunner
        private set

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
        settings = SettingsStore(this)
        db = Db { settings.sqlConfig() }
        repo = PersonRepository(db)
        drive = DriveClient(http, settings)
        api = ApiRunner(http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build())
        imageHttp = http.newBuilder()
            .addInterceptor { chain ->
                // Drive'daki fotoğraflar yetki başlığı ile indirilir.
                val req = chain.request()
                if (drive.isDriveUrl(req.url.toString())) {
                    val first = chain.proceed(req.newBuilder().header("Authorization", "Bearer ${drive.token()}").build())
                    if (first.code != 401) {
                        first
                    } else {
                        first.close()
                        chain.proceed(req.newBuilder().header("Authorization", "Bearer ${drive.token(force = true)}").build())
                    }
                } else {
                    chain.proceed(req)
                }
            }
            .build()
    }

    private lateinit var imageHttp: OkHttpClient

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(imageHttp)
        // Drive önbellek başlığı göndermez; fotoğraflar dosya kimliğine göre kalıcı önbelleğe alınır.
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()
}
