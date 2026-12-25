package com.vmtube.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.crossfade
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.data.cache.HomeFeedCache
import com.vmtube.app.data.db.VmTubeDatabase
import com.vmtube.app.data.engine.YtDlpEngine
import com.vmtube.app.data.network.AppUpdateManager
import com.vmtube.app.data.network.DiscordRpcManager
import com.vmtube.app.data.network.InnertubeClient
import com.vmtube.app.data.network.LyricsRepository
import com.vmtube.app.data.network.SponsorBlockClient
import com.vmtube.app.data.network.VMTubeAccountManager
import com.vmtube.app.data.settings.SettingsRepository
import com.vmtube.app.download.DownloadManager
import com.vmtube.app.player.PlayerController
import com.vmtube.cast.protocol.Ipv4FirstDnsPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class VMTubeApplication : Application(), SingletonImageLoader.Factory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val contentLoadLock = Any()
    private val contentLoadSeq = AtomicLong(0L)
    private val activeContentLoads = LinkedHashMap<Long, String>()

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _backgroundContentLoadLabel = MutableStateFlow<String?>(null)
    val backgroundContentLoadLabel: StateFlow<String?> = _backgroundContentLoadLabel.asStateFlow()

    lateinit var appLogger: AppLogger
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var storageManager: StorageManager
        private set
    lateinit var database: VmTubeDatabase
        private set
    lateinit var homeFeedCache: HomeFeedCache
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
    lateinit var discordRpcManager: DiscordRpcManager
        private set
    lateinit var castManager: com.vmtube.app.cast.CastManager
        private set
    lateinit var vmTubeAccountManager: VMTubeAccountManager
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
        homeFeedCache = HomeFeedCache(File(cacheDir, "home_feed_cache"))
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        okHttpClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    Ipv4FirstDnsPolicy.prioritizeIpv4(Dns.SYSTEM.lookup(hostname))
            })
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        innertubeClient = InnertubeClient(okHttpClient, appLogger)
        lyricsRepository = LyricsRepository(okHttpClient, innertubeClient, database, appLogger)
        sponsorBlockClient = SponsorBlockClient(okHttpClient, appLogger)
        ytDlpEngine = YtDlpEngine(this, appLogger)
        castManager = com.vmtube.app.cast.CastManager(this, appLogger)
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
            castManager = castManager,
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
        discordRpcManager = DiscordRpcManager(
            context = this,
            httpClient = okHttpClient,
            settingsRepository = settingsRepository,
            logger = appLogger
        )
        discordRpcManager.startObserving(playerController.uiState)

        vmTubeAccountManager = VMTubeAccountManager(
            httpClient = okHttpClient,
            settingsRepository = settingsRepository,
            database = database,
            logger = appLogger
        )
        vmTubeAccountManager.setPlaybackSessionAdoptHandler { syncedSession, force ->
            playerController.adoptSyncedPlaybackSessionIfIdle(syncedSession, force)
        }

        // Defer non-urgent background warmups so cold launch prioritizes the Home feed
        appScope.launch {
            launch {
                delay(700L)
                innertubeClient.warmUp()
            }
            delay(1_200L)
            ytDlpEngine.initAsync()
        }
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "image_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .crossfade(120)
            .build()
    }

    fun setAppInForeground(foreground: Boolean) {
        _isAppInForeground.value = foreground
    }

    fun beginBackgroundContentLoad(label: String): Long {
        val token = contentLoadSeq.incrementAndGet()
        val latestLabel = synchronized(contentLoadLock) {
            activeContentLoads[token] = label
            activeContentLoads.values.lastOrNull()
        }
        _backgroundContentLoadLabel.value = latestLabel
        return token
    }

    fun endBackgroundContentLoad(token: Long) {
        val nextLabel = synchronized(contentLoadLock) {
            activeContentLoads.remove(token)
            activeContentLoads.values.lastOrNull()
        }
        _backgroundContentLoadLabel.value = nextLabel
    }

    fun hasActiveBackgroundContentLoad(): Boolean = synchronized(contentLoadLock) {
        activeContentLoads.isNotEmpty()
    }

    companion object {
        fun from(context: Context): VMTubeApplication {
            return context.applicationContext as VMTubeApplication
        }
    }
}
