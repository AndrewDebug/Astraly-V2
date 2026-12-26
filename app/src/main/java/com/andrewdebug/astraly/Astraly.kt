package com.andrewdebug.astraly

import android.app.Application
import com.andrewdebug.astraly.data.CatalogRepository
import com.andrewdebug.astraly.data.Discovery
import com.andrewdebug.astraly.data.LibraryStore
import com.andrewdebug.astraly.data.MusicCatalog
import com.andrewdebug.astraly.data.OfflineLibrary
import com.andrewdebug.astraly.data.PipeDownloader
import com.andrewdebug.astraly.data.Settings
import com.andrewdebug.astraly.playback.Playback
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class Astraly : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
    val catalog = MusicCatalog()
    internal val metadata by lazy { CatalogRepository(http, catalog) }
    internal val discovery by lazy { Discovery(catalog, metadata) }
    val store by lazy { LibraryStore(this) }
    val offline by lazy { OfflineLibrary(this) }
    internal val connect by lazy { com.andrewdebug.astraly.playback.ExternalPlaybackBridge(this) }
    val playback by lazy { Playback(this) }
    val settings by lazy {
        store.settings.stateIn(scope, SharingStarted.Eagerly, Settings())
    }

    override fun onCreate() {
        super.onCreate()
        NewPipe.init(PipeDownloader(http), Localization("pt", "BR"), ContentCountry("BR"))
    }
}
