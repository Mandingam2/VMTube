package com.vmtube.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.data.db.VmTubeDatabase
import com.vmtube.app.data.engine.YtDlpEngine
import com.vmtube.app.data.network.AppUpdateManager
import com.vmtube.app.data.network.InnertubeClient
import com.vmtube.app.data.network.LyricsRepository
import com.vmtube.app.data.network.SponsorBlockClient
import com.vmtube.app.data.settings.SettingsRepository
import com.vmtube.app.download.DownloadManager
import com.vmtube.app.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class VMTubeApplication : Application(), SingletonImageLoader.Factory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var appLogger: AppLogger
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var storageManager: StorageManager
        private set
    lateinit var database: VmTubeDatabase
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var innertubeClient: InnertubeClient
        private set
    lateinit var lyricsRepository: LyricsRepository
        private set
    lateinit var sponsorBlockClient: SponsorBlockClient
        private set
    lateinit var ytDlpEngine: YtDlpEngine
        private set
    lateinit var playerController: PlayerController
        private set
    lateinit var downloadManager: DownloadManager
        private set
    lateinit var appUpdateManager: AppUpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        appLogger = AppLogger(this).apply {
            installUncaughtExceptionHandler()
            info("VMTubeApp", "Application started")
        }
        settingsRepository = SettingsRepository(this)
        storageManager = StorageManager(this, appLogger)
        database = VmTubeDatabase(this)
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        innertubeClient = InnertubeClient(okHttpClient, appLogger)
        lyricsRepository = LyricsRepository(okHttpClient, innertubeClient, database, appLogger)
        sponsorBlockClient = SponsorBlockClient(okHttpClient, appLogger)
        ytDlpEngine = YtDlpEngine(this, appLogger)
        playerController = PlayerController(
            context = this,
            okHttpClient = okHttpClient,
            database = database,
            storageManager = storageManager,
            settingsRepository = settingsRepository,
            ytDlpEngine = ytDlpEngine,
            innertubeClient = innertubeClient,
            lyricsRepository = lyricsRepository,
            sponsorBlockClient = sponsorBlockClient,
            logger = appLogger
        )
        downloadManager = DownloadManager(
            context = this,
            ytDlpEngine = ytDlpEngine,
            innertubeClient = innertubeClient,
            lyricsRepository = lyricsRepository,
            storageManager = storageManager,
            database = database,
            settingsRepository = settingsRepository,
            logger = appLogger
        )
        appUpdateManager = AppUpdateManager(
            context = this,
            httpClient = okHttpClient,
            settingsRepository = settingsRepository,
            logger = appLogger
        )

        appScope.launch {
            launch { innertubeClient.warmUp() }
            ytDlpEngine.initAsync()
        }
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .build()
    }

    companion object {
        fun from(context: Context): VMTubeApplication {
            return context.applicationContext as VMTubeApplication
        }
    }
}
