package com.torplay.tv

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.app.SearchManager
import android.content.pm.PackageManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class MainActivity : AppCompatActivity() {

    private enum class QualityFilter { ALL, UHD_4K, FHD_1080, HD_720, HDR }
    private enum class SortMode { SEEDS, SIZE, DATE }

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var storage: StorageManager
    private lateinit var searchEngine: SearchEngine
    private lateinit var torrServeClient: TorrServeClient
    private lateinit var torrServeStarter: TorrServeStarter
    private lateinit var playerController: PlayerController
    private lateinit var playerPrefs: PlayerPrefs
    private lateinit var maintenanceManager: MaintenanceManager
    private lateinit var updateManager: UpdateManager
    private lateinit var tmdbClient: TmdbClient
    private lateinit var kinopoiskClient: KinopoiskClient
    private lateinit var kinopoiskDevClient: KinopoiskDevClient
    private lateinit var torrentShowcaseClient: TorrentShowcaseClient
    private lateinit var posterLoader: PosterLoader
    private lateinit var savedListsDialogHelper: SavedListsDialogHelper
    private lateinit var movieDetailsDialogHelper: MovieDetailsDialogHelper
    private lateinit var wifiSyncManager: WifiSyncManager
    private lateinit var wifiSyncDialogHelper: WifiSyncDialogHelper
    private lateinit var adapter: TorrentAdapter
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var favoriteTorrentAdapter: FavoriteTorrentAdapter
    private lateinit var recentSearchAdapter: RecentSearchAdapter
    private lateinit var genreFilterAdapter: GenreFilterAdapter
    private lateinit var tmdbDailyAdapter: CatalogAdapter
    private lateinit var tmdbTrendingAdapter: CatalogAdapter
    private lateinit var tmdbNowPlayingAdapter: CatalogAdapter
    private lateinit var tmdbSeriesAdapter: CatalogAdapter
    private lateinit var tmdbSearchAdapter: CatalogAdapter
    private lateinit var torrentTrendingAdapter: TorrentShowcaseAdapter
    private lateinit var torrentNewAdapter: TorrentShowcaseAdapter
    private lateinit var torrentSeriesAdapter: TorrentShowcaseAdapter

    private lateinit var btnTorrServeStatus: LinearLayout
    private lateinit var viewStatusDot: View
    private lateinit var tvTorrServeStatus: TextView
    private lateinit var btnFavorites: TextView
    private lateinit var btnWatchlist: TextView
    private lateinit var btnHistory: TextView
    private lateinit var btnSettings: TextView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: TextView
    private lateinit var btnVoiceSearch: LinearLayout
    private lateinit var btnSearch: TextView
    private lateinit var rvRecentSearches: RecyclerView
    private lateinit var layoutFilters: LinearLayout
    private lateinit var btnFilterAll: TextView
    private lateinit var btnFilter4k: TextView
    private lateinit var btnFilter1080: TextView
    private lateinit var btnFilter720: TextView
    private lateinit var btnFilterHdr: TextView
    private lateinit var btnFilterDub: TextView
    private lateinit var btnFilterNoCam: TextView
    private lateinit var btnFilterLiveSeeds: TextView
    private lateinit var btnSort: TextView
    private lateinit var tvSearchMeta: TextView
    private lateinit var scrollHomeShelves: ScrollView
    private lateinit var layoutHomeShelves: LinearLayout
    private lateinit var layoutTmdbNotice: LinearLayout
    private lateinit var progressTmdb: ProgressBar
    private lateinit var tvTmdbNotice: TextView
    private lateinit var rvGenreFilter: RecyclerView
    private lateinit var layoutDailyTopHeader: LinearLayout
    private lateinit var tvTmdbDailyHeader: TextView
    private lateinit var progressDailyTop: ProgressBar
    private lateinit var btnRefreshDailyTop: TextView
    private lateinit var rvTmdbDailyTop: RecyclerView
    private lateinit var tvTmdbTrendingHeader: TextView
    private lateinit var rvTmdbTrending: RecyclerView
    private lateinit var tvTmdbNowPlayingHeader: TextView
    private lateinit var rvTmdbNowPlaying: RecyclerView
    private lateinit var tvTmdbSeriesHeader: TextView
    private lateinit var rvTmdbSeries: RecyclerView
    private lateinit var tvTorrentTrendingHeader: TextView
    private lateinit var rvTorrentTrending: RecyclerView
    private lateinit var tvTorrentNewHeader: TextView
    private lateinit var rvTorrentNew: RecyclerView
    private lateinit var tvTorrentSeriesHeader: TextView
    private lateinit var rvTorrentSeries: RecyclerView
    private lateinit var tvFavoritesHeader: TextView
    private lateinit var rvFavorites: RecyclerView
    private lateinit var tvHistoryHeader: TextView
    private lateinit var rvHistory: RecyclerView
    private lateinit var layoutTmdbSearchResults: LinearLayout
    private lateinit var rvTmdbSearchResults: RecyclerView
    private lateinit var rvResults: RecyclerView
    private lateinit var layoutEmpty: LinearLayout
    private lateinit var progressSearch: ProgressBar
    private lateinit var tvEmptyMessage: TextView
    private lateinit var layoutLoadingOverlay: FrameLayout
    private lateinit var tvLoadingTitle: TextView
    private lateinit var tvLoadingStep: TextView
    private lateinit var progressBuffer: ProgressBar
    private lateinit var tvLoadingStats: TextView

    private var searchJob: Job? = null
    private var launchJob: Job? = null
    private var mirrorCheckJob: Job? = null
    private var torrServeManagerJob: Job? = null
    private var tmdbLoadJob: Job? = null
    private var tmdbSearchJob: Job? = null
    private var dailyTopJob: Job? = null
    private var focusEnrichJob: Job? = null
    private var runtimeBatchJob: Job? = null
    private var dailyTopItems: List<CatalogItem> = emptyList()
    private var dailyTopLoading: Boolean = false
    private var selectedShowcaseGenre: String? = null
    private var genreDiscoverItems: List<CatalogItem> = emptyList()
    private var genreDiscoverJob: Job? = null
    private val catalogMetaCache = ConcurrentHashMap<String, CatalogEnrichedMeta>()
    private val catalogMetaInFlight = ConcurrentHashMap.newKeySet<String>()
    private var pendingStorageAction: (() -> Unit)? = null
    private var tmdbLoadedOnce: Boolean = false
    private var tmdbShelves: CatalogShelves? = null
    private var catalogFallbackNotice: String? = null
    private var torrentShelves: TorrentShowcaseShelves? = null
    private var tmdbIsLoading: Boolean = false
    private var lastPlayedHash: String = ""
    private var waitingForPlayerReturn: Boolean = false
    private var isSettingsDialogOpen: Boolean = false
    private var updateCheckJob: Job? = null
    private var lastSuccessfulUpdateCheckMs: Long = 0L
    private var lastPromptedUpdateVersion: String = ""
    private var pendingUpdateRelease: UpdateManager.ReleaseInfo? = null

    private var allResults: List<TorrentItem> = emptyList()
    private var activePreferredYear: String = ""
    private var lastSourceName: String = ""
    private var currentFilter: QualityFilter = QualityFilter.ALL
    private var currentSort: SortMode = SortMode.SEEDS
    private var hideCamReleases: Boolean = false
    private var onlyLiveSeeds: Boolean = false
    private var onlyDubReleases: Boolean = false
    private var hide4kReleases: Boolean = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceDialog: Dialog? = null

    private val voicePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startInAppSpeechRecognizer()
        } else {
            Toast.makeText(this, getString(R.string.voice_permission_needed), Toast.LENGTH_LONG).show()
            launchSystemVoiceActivity()
        }
    }

    private val voiceSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val spoken = extractSpokenQuery(data)
        if (spoken.isNotBlank()) {
            applySpokenQuery(spoken)
        } else if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(this, getString(R.string.voice_no_match), Toast.LENGTH_SHORT).show()
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        val action = pendingStorageAction
        pendingStorageAction = null
        action?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        SystemUiHelper.applyImmersiveFullscreen(window)
        SystemUiHelper.applySafeSystemBarPadding(findViewById(R.id.layoutMainRoot))

        AppLogger.init(this)
        storage = StorageManager(this)
        searchEngine = SearchEngine(storage)
        torrServeClient = TorrServeClient(storage)
        torrServeStarter = TorrServeStarter(storage, torrServeClient)
        playerController = PlayerController(this)
        playerPrefs = PlayerPrefs(this)
        maintenanceManager = MaintenanceManager(this)
        updateManager = UpdateManager(this, storage)
        tmdbClient = TmdbClient(storage)
        kinopoiskClient = KinopoiskClient(storage)
        kinopoiskDevClient = KinopoiskDevClient(storage)
        torrentShowcaseClient = TorrentShowcaseClient(storage)
        posterLoader = PosterLoader(this, storage)
        movieDetailsDialogHelper = MovieDetailsDialogHelper(
            activity = this,
            storage = storage,
            uiScope = uiScope,
            tmdbClient = tmdbClient,
            kinopoiskClient = kinopoiskClient,
            kinopoiskDevClient = kinopoiskDevClient,
            posterLoader = posterLoader,
            enrichFromCache = { item ->
                val cachedMeta = catalogMetaCache[item.stableKey()]
                if (cachedMeta != null) {
                    item.copy(
                        runtimeMinutes = if (item.runtimeMinutes > 0) item.runtimeMinutes else cachedMeta.runtimeMinutes,
                        bestQuality = item.bestQuality.ifBlank { cachedMeta.bestQuality },
                        bestSeeds = if (item.bestSeeds > 0) item.bestSeeds else cachedMeta.bestSeeds,
                        bestPeers = if (item.bestPeers > 0) item.bestPeers else cachedMeta.bestPeers
                    )
                } else {
                    item
                }
            },
            onRuntimeUpdated = { key, mins ->
                val prev = catalogMetaCache[key] ?: CatalogEnrichedMeta()
                val updated = prev.copy(runtimeMinutes = mins)
                catalogMetaCache[key] = updated
                broadcastCatalogMetadataUpdate(key, updated)
            },
            onUpdateWatchlistButtonUi = { updateWatchlistButtonUi() },
            onFindTorrents = { item ->
                val query = item.torrentSearchQuery()
                etSearch.setText(query)
                etSearch.setSelection(query.length)
                updateFavoriteButtonUi()
                performSearch(
                    fallbackQueries = item.fallbackSearchQueries(),
                    preferredYear = item.year
                )
            }
        )
        savedListsDialogHelper = SavedListsDialogHelper(
            activity = this,
            storage = storage,
            uiScope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            applyCachedMeta = { items -> applyCachedMeta(items) },
            onOpenTorrent = { item -> openTorrent(item) },
            onOpenHistoryEntry = { item, entry -> openHistoryEntry(item, entry) },
            onToggleFavoriteTorrent = { item -> handleToggleFavoriteTorrent(item) },
            onToggleFavoriteFromHistory = { entry -> toggleFavoriteFromHistoryEntry(entry) },
            onSearchCleanQuery = { cleanQuery ->
                etSearch.setText(cleanQuery)
                etSearch.setSelection(cleanQuery.length)
                performSearch()
            },
            onOpenMovieDetails = { movie -> showMovieDetailsDialog(movie) },
            onRefreshFavoritesUi = { refreshFavoritesAcrossUi() },
            onUpdateWatchlistButtonUi = { updateWatchlistButtonUi() },
            onRefreshHomeShelves = { refreshHomeShelves() }
        )
        wifiSyncManager = WifiSyncManager(this, storage)
        wifiSyncDialogHelper = WifiSyncDialogHelper(
            activity = this,
            storage = storage,
            wifiSyncManager = wifiSyncManager,
            onSyncCompleted = { refreshUiAfterWifiSync() }
        )

        hideCamReleases = storage.hideCamReleases
        onlyLiveSeeds = storage.onlyLiveSeeds
        onlyDubReleases = storage.onlyDubReleases
        hide4kReleases = storage.hide4kReleases

        bindViews()
        setupListeners()
        updateFilterChipsUi()
        updateFavoriteButtonUi()
        updateWatchlistButtonUi()

        updateClearSearchButtonUi()
        refreshHomeShelves()
        loadTmdbShowcase(force = false)
        etSearch.requestFocus()
        refreshTorrServeStatus(autoStart = true, silentOnly = true)
        scheduleAutoUpdateCheck(initialDelayMs = 1_500L)
        handleAutoSearchIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutoSearchIntent(intent)
    }

    private fun handleAutoSearchIntent(intent: Intent?) {
        val autoQuery = intent?.getStringExtra(EXTRA_AUTO_SEARCH_QUERY)?.trim().orEmpty()
        if (autoQuery.isBlank()) return
        intent?.removeExtra(EXTRA_AUTO_SEARCH_QUERY)
        etSearch.setText(autoQuery)
        etSearch.setSelection(autoQuery.length)
        updateClearSearchButtonUi()
        performSearch()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            SystemUiHelper.applyImmersiveFullscreen(window)
        }
    }

    override fun onResume() {
        super.onResume()
        SystemUiHelper.applyImmersiveFullscreen(window)
        if (waitingForPlayerReturn) {
            waitingForPlayerReturn = false
            val hashToStop = lastPlayedHash
            lastPlayedHash = ""
            val switchedHash = BuiltInPlayerActivity.consumeSwitchedTorrentHash()
            uiScope.launch {
                if (hashToStop.isNotBlank()) {
                    torrServeClient.stopAndRemoveTorrent(hashToStop)
                }
                if (switchedHash.isNotBlank() && !switchedHash.equals(hashToStop, ignoreCase = true)) {
                    torrServeClient.stopAndRemoveTorrent(switchedHash)
                }
            }
        }
        updateWatchlistButtonUi()
        if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
            refreshHomeShelves()
        }
        refreshTorrServeStatus(autoStart = false)
        showPendingUpdateIfReady()
        scheduleAutoUpdateCheck(initialDelayMs = 1_200L)
    }

    override fun onStart() {
        super.onStart()
        wifiSyncManager.startServer { peerName, stats ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshUiAfterWifiSync()
                Toast.makeText(
                    this,
                    "⇄ Синхронизация от $peerName: ${stats.summaryText()}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        wifiSyncManager.stopServer()
    }

    override fun onDestroy() {
        super.onDestroy()
        wifiSyncManager.stopServer()
        releaseVoiceRecognizer()
        uiScope.cancel()
    }

    private fun refreshUiAfterWifiSync() {
        updateFavoriteButtonUi()
        updateWatchlistButtonUi()
        adapter.notifyDataSetChanged()
        torrentTrendingAdapter.notifyDataSetChanged()
        torrentNewAdapter.notifyDataSetChanged()
        torrentSeriesAdapter.notifyDataSetChanged()
        if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
            refreshHomeShelves()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_SEARCH,
                KeyEvent.KEYCODE_VOICE_ASSIST,
                KeyEvent.KEYCODE_ASSIST -> {
                    if (layoutLoadingOverlay.visibility != View.VISIBLE) {
                        startVoiceSearch()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSearchRequested(): Boolean {
        if (layoutLoadingOverlay.visibility != View.VISIBLE) {
            startVoiceSearch()
        }
        return true
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (layoutLoadingOverlay.visibility == View.VISIBLE) {
            launchJob?.cancel()
            hideLoadingOverlay()
            val hashToDrop = lastPlayedHash
            lastPlayedHash = ""
            if (hashToDrop.isNotBlank()) {
                uiScope.launch { torrServeClient.stopAndRemoveTorrent(hashToDrop) }
            }
            return
        }
        if (layoutFilters.visibility == View.VISIBLE ||
            rvResults.visibility == View.VISIBLE ||
            layoutTmdbSearchResults.visibility == View.VISIBLE
        ) {
            searchJob?.cancel()
            tmdbSearchJob?.cancel()
            allResults = emptyList()
            adapter.submitList(emptyList())
            tmdbSearchAdapter.submitList(emptyList())
            layoutTmdbSearchResults.visibility = View.GONE
            layoutFilters.visibility = View.GONE
            rvResults.visibility = View.GONE
            refreshHomeShelves()
            etSearch.requestFocus()
            return
        }
        super.onBackPressed()
    }

    private fun showPendingUpdateIfReady() {
        val pending = pendingUpdateRelease ?: return
        if (isFinishing || isDestroyed || isSettingsDialogOpen || layoutLoadingOverlay.visibility == View.VISIBLE) {
            return
        }
        pendingUpdateRelease = null
        lastPromptedUpdateVersion = pending.versionLabel
        updateManager.showUpdateDialog(
            activityContext = this,
            release = pending,
            currentVersionName = BuildConfig.VERSION_NAME,
            manualCheck = false
        )
    }

    private fun scheduleAutoUpdateCheck(initialDelayMs: Long) {
        if (!storage.autoCheckUpdates) return
        if (updateCheckJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (lastSuccessfulUpdateCheckMs > 0L && (now - lastSuccessfulUpdateCheckMs) < AUTO_UPDATE_COOLDOWN_MS) {
            return
        }

        updateCheckJob = uiScope.launch {
            delay(initialDelayMs)
            var result = updateManager.checkLatestReleaseDetailed()
            if (result.release == null) {
                // Retry once in case TV Wi-Fi was still waking up from standby
                delay(6_000L)
                if (isFinishing || isDestroyed || !storage.autoCheckUpdates) return@launch
                result = updateManager.checkLatestReleaseDetailed()
            }

            val release = result.release ?: return@launch
            lastSuccessfulUpdateCheckMs = System.currentTimeMillis()

            if (isFinishing || isDestroyed) return@launch
            if (!updateManager.isNewerRelease(release, BuildConfig.VERSION_NAME)) return@launch
            if (release.versionLabel == lastPromptedUpdateVersion) return@launch

            if (isSettingsDialogOpen || layoutLoadingOverlay.visibility == View.VISIBLE) {
                pendingUpdateRelease = release
                Toast.makeText(
                    this@MainActivity,
                    "Доступно обновление TorPlay v${release.versionLabel}",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }

            lastPromptedUpdateVersion = release.versionLabel
            updateManager.showUpdateDialog(
                activityContext = this@MainActivity,
                release = release,
                currentVersionName = BuildConfig.VERSION_NAME,
                manualCheck = false
            )
        }
    }

    private fun bindViews() {
        btnTorrServeStatus = findViewById(R.id.btnTorrServeStatus)
        viewStatusDot = findViewById(R.id.viewStatusDot)
        tvTorrServeStatus = findViewById(R.id.tvTorrServeStatus)
        btnFavorites = findViewById(R.id.btnFavorites)
        btnWatchlist = findViewById(R.id.btnWatchlist)
        btnHistory = findViewById(R.id.btnHistory)
        btnSettings = findViewById(R.id.btnSettings)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        btnVoiceSearch = findViewById(R.id.btnVoiceSearch)
        btnSearch = findViewById(R.id.btnSearch)
        rvRecentSearches = findViewById(R.id.rvRecentSearches)
        layoutFilters = findViewById(R.id.layoutFilters)
        btnFilterAll = findViewById(R.id.btnFilterAll)
        btnFilter4k = findViewById(R.id.btnFilter4k)
        btnFilter1080 = findViewById(R.id.btnFilter1080)
        btnFilter720 = findViewById(R.id.btnFilter720)
        btnFilterHdr = findViewById(R.id.btnFilterHdr)
        btnFilterDub = findViewById(R.id.btnFilterDub)
        btnFilterNoCam = findViewById(R.id.btnFilterNoCam)
        btnFilterLiveSeeds = findViewById(R.id.btnFilterLiveSeeds)
        btnSort = findViewById(R.id.btnSort)
        tvSearchMeta = findViewById(R.id.tvSearchMeta)
        scrollHomeShelves = findViewById(R.id.scrollHomeShelves)
        layoutHomeShelves = findViewById(R.id.layoutHomeShelves)
        layoutTmdbNotice = findViewById(R.id.layoutTmdbNotice)
        progressTmdb = findViewById(R.id.progressTmdb)
        tvTmdbNotice = findViewById(R.id.tvTmdbNotice)
        rvGenreFilter = findViewById(R.id.rvGenreFilter)
        layoutDailyTopHeader = findViewById(R.id.layoutDailyTopHeader)
        tvTmdbDailyHeader = findViewById(R.id.tvTmdbDailyHeader)
        progressDailyTop = findViewById(R.id.progressDailyTop)
        btnRefreshDailyTop = findViewById(R.id.btnRefreshDailyTop)
        rvTmdbDailyTop = findViewById(R.id.rvTmdbDailyTop)
        tvTmdbTrendingHeader = findViewById(R.id.tvTmdbTrendingHeader)
        rvTmdbTrending = findViewById(R.id.rvTmdbTrending)
        tvTmdbNowPlayingHeader = findViewById(R.id.tvTmdbNowPlayingHeader)
        rvTmdbNowPlaying = findViewById(R.id.rvTmdbNowPlaying)
        tvTmdbSeriesHeader = findViewById(R.id.tvTmdbSeriesHeader)
        rvTmdbSeries = findViewById(R.id.rvTmdbSeries)
        tvTorrentTrendingHeader = findViewById(R.id.tvTorrentTrendingHeader)
        rvTorrentTrending = findViewById(R.id.rvTorrentTrending)
        tvTorrentNewHeader = findViewById(R.id.tvTorrentNewHeader)
        rvTorrentNew = findViewById(R.id.rvTorrentNew)
        tvTorrentSeriesHeader = findViewById(R.id.tvTorrentSeriesHeader)
        rvTorrentSeries = findViewById(R.id.rvTorrentSeries)
        tvFavoritesHeader = findViewById(R.id.tvFavoritesHeader)
        rvFavorites = findViewById(R.id.rvFavorites)
        tvHistoryHeader = findViewById(R.id.tvHistoryHeader)
        rvHistory = findViewById(R.id.rvHistory)
        layoutTmdbSearchResults = findViewById(R.id.layoutTmdbSearchResults)
        rvTmdbSearchResults = findViewById(R.id.rvTmdbSearchResults)
        rvResults = findViewById(R.id.rvResults)
        layoutEmpty = findViewById(R.id.layoutEmpty)
        progressSearch = findViewById(R.id.progressSearch)
        tvEmptyMessage = findViewById(R.id.tvEmptyMessage)
        layoutLoadingOverlay = findViewById(R.id.layoutLoadingOverlay)
        tvLoadingTitle = findViewById(R.id.tvLoadingTitle)
        tvLoadingStep = findViewById(R.id.tvLoadingStep)
        progressBuffer = findViewById(R.id.progressBuffer)
        tvLoadingStats = findViewById(R.id.tvLoadingStats)

        adapter = TorrentAdapter(
            isFavorite = { item -> storage.isFavoriteTorrent(item) },
            onItemClick = { item -> openTorrent(item) },
            onToggleFavorite = { item -> handleToggleFavoriteTorrent(item) }
        )
        rvResults.layoutManager = LinearLayoutManager(this)
        rvResults.adapter = adapter

        recentSearchAdapter = RecentSearchAdapter(
            onItemClick = { query ->
                etSearch.setText(query)
                etSearch.setSelection(query.length)
                updateFavoriteButtonUi()
                performSearch()
            },
            onItemMenu = { query ->
                showShelfActionDialog(
                    title = getString(R.string.action_recent_title),
                    subtitle = query,
                    deleteOneLabel = getString(R.string.action_recent_delete_one),
                    clearAllLabel = getString(R.string.action_recent_clear_all),
                    onDeleteOne = {
                        storage.removeRecentSearch(query)
                        refreshHomeShelves()
                        Toast.makeText(this, "Запрос удалён", Toast.LENGTH_SHORT).show()
                    },
                    onClearAll = {
                        storage.clearRecentSearches()
                        refreshHomeShelves()
                        Toast.makeText(this, "Недавние запросы очищены", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        )
        rvRecentSearches.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvRecentSearches.adapter = recentSearchAdapter

        favoriteTorrentAdapter = FavoriteTorrentAdapter(
            onItemClick = { fav ->
                openTorrent(fav.toTorrentItem())
            },
            onItemRemove = { fav ->
                storage.removeFavoriteTorrent(fav.id)
                refreshFavoritesAcrossUi()
                Toast.makeText(this, "Удалено из избранного", Toast.LENGTH_SHORT).show()
            },
            onItemMenu = { fav ->
                showShelfActionDialog(
                    title = getString(R.string.action_favorite_title),
                    subtitle = fav.title,
                    deleteOneLabel = getString(R.string.action_favorite_delete_one),
                    clearAllLabel = getString(R.string.action_favorite_clear_all),
                    onDeleteOne = {
                        storage.removeFavoriteTorrent(fav.id)
                        refreshFavoritesAcrossUi()
                        Toast.makeText(this, "Удалено из избранного", Toast.LENGTH_SHORT).show()
                    },
                    onClearAll = {
                        storage.clearFavoriteTorrents()
                        refreshFavoritesAcrossUi()
                        Toast.makeText(this, "Избранное очищено", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        )
        rvFavorites.layoutManager = LinearLayoutManager(this)
        rvFavorites.adapter = favoriteTorrentAdapter

        historyAdapter = HistoryAdapter(
            onItemClick = { entry ->
                val torrentItem = TorrentItem(
                    title = entry.title,
                    magnet = entry.link
                )
                openHistoryEntry(torrentItem, entry)
            },
            onItemMenu = { entry ->
                val label = if (entry.episodeLabel.isNotBlank()) {
                    "${entry.title} — ${entry.episodeLabel}"
                } else {
                    entry.title
                }
                val isFav = storage.isFavoriteTorrent(TorrentItem(title = entry.title, magnet = entry.link))
                showShelfActionDialog(
                    title = getString(R.string.action_history_title),
                    subtitle = label,
                    deleteOneLabel = getString(R.string.action_history_delete_one),
                    clearAllLabel = getString(R.string.action_history_clear_all),
                    extraActionLabel = getString(
                        if (isFav) R.string.action_history_fav_remove else R.string.action_history_fav_add
                    ),
                    onExtraAction = { toggleFavoriteFromHistoryEntry(entry) },
                    onDeleteOne = {
                        storage.removeWatchHistoryItem(entry.id)
                        refreshHomeShelves()
                        Toast.makeText(this, "Удалено из истории", Toast.LENGTH_SHORT).show()
                    },
                    onClearAll = {
                        storage.clearWatchHistory()
                        refreshHomeShelves()
                        Toast.makeText(this, "История просмотров очищена", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        )
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter
        rvFavorites.isNestedScrollingEnabled = false
        rvHistory.isNestedScrollingEnabled = false

        genreFilterAdapter = GenreFilterAdapter { genre ->
            onShowcaseGenreSelected(genre)
        }
        rvGenreFilter.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvGenreFilter.adapter = genreFilterAdapter

        tmdbDailyAdapter = CatalogAdapter(
            scope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            onItemFocused = { item -> scheduleCatalogItemEnrichment(item) },
            onItemClick = { item -> showMovieDetailsDialog(item) }
        )
        rvTmdbDailyTop.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTmdbDailyTop.adapter = tmdbDailyAdapter

        tmdbTrendingAdapter = CatalogAdapter(
            scope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            onItemFocused = { item -> scheduleCatalogItemEnrichment(item) },
            onItemClick = { item -> showMovieDetailsDialog(item) }
        )
        rvTmdbTrending.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTmdbTrending.adapter = tmdbTrendingAdapter

        tmdbNowPlayingAdapter = CatalogAdapter(
            scope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            onItemFocused = { item -> scheduleCatalogItemEnrichment(item) },
            onItemClick = { item -> showMovieDetailsDialog(item) }
        )
        rvTmdbNowPlaying.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTmdbNowPlaying.adapter = tmdbNowPlayingAdapter

        tmdbSeriesAdapter = CatalogAdapter(
            scope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            onItemFocused = { item -> scheduleCatalogItemEnrichment(item) },
            onItemClick = { item -> showMovieDetailsDialog(item) }
        )
        rvTmdbSeries.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTmdbSeries.adapter = tmdbSeriesAdapter

        tmdbSearchAdapter = CatalogAdapter(
            scope = uiScope,
            tmdbClient = tmdbClient,
            posterLoader = posterLoader,
            compact = true,
            onItemFocused = { item -> scheduleCatalogItemEnrichment(item) },
            onItemClick = { item -> showMovieDetailsDialog(item) }
        )
        rvTmdbSearchResults.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTmdbSearchResults.adapter = tmdbSearchAdapter

        torrentTrendingAdapter = TorrentShowcaseAdapter(
            isFavorite = { item -> storage.isFavoriteTorrent(item) },
            onItemClick = { item -> openTorrent(item) },
            onItemMenu = { item -> showTorrentShowcaseActionDialog(item) }
        )
        rvTorrentTrending.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTorrentTrending.adapter = torrentTrendingAdapter

        torrentNewAdapter = TorrentShowcaseAdapter(
            isFavorite = { item -> storage.isFavoriteTorrent(item) },
            onItemClick = { item -> openTorrent(item) },
            onItemMenu = { item -> showTorrentShowcaseActionDialog(item) }
        )
        rvTorrentNew.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTorrentNew.adapter = torrentNewAdapter

        torrentSeriesAdapter = TorrentShowcaseAdapter(
            isFavorite = { item -> storage.isFavoriteTorrent(item) },
            onItemClick = { item -> openTorrent(item) },
            onItemMenu = { item -> showTorrentShowcaseActionDialog(item) }
        )
        rvTorrentSeries.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTorrentSeries.adapter = torrentSeriesAdapter
    }

    private fun setupListeners() {
        btnTorrServeStatus.setOnClickListener {
            refreshTorrServeStatus(autoStart = true)
        }
        btnTorrServeStatus.setOnLongClickListener {
            showTorrServeManagerDialog()
            true
        }
        btnTorrServeStatus.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && keyCode == KeyEvent.KEYCODE_MENU) {
                showTorrServeManagerDialog()
                true
            } else {
                false
            }
        }

        btnFavorites.setOnClickListener {
            showFavoritesDialog()
        }

        btnWatchlist.setOnClickListener {
            showWatchlistDialog()
        }

        btnHistory.setOnClickListener {
            showHistoryDialog()
        }

        btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        btnClearSearch.setOnClickListener {
            etSearch.setText("")
            updateClearSearchButtonUi()
            etSearch.requestFocus()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateClearSearchButtonUi()
            }
        })

        btnRefreshDailyTop.setOnClickListener {
            if (dailyTopLoading) return@setOnClickListener
            Toast.makeText(this, "Подбираем новые фильмы с сидами…", Toast.LENGTH_SHORT).show()
            loadDailyTopShowcase(forceReroll = true)
        }

        layoutTmdbNotice.setOnClickListener {
            if (storage.activeCatalogRequiresKey() && storage.activeCatalogKey().isBlank()) {
                showSettingsDialog(focusCatalogKey = true)
            } else {
                loadTmdbShowcase(force = true)
            }
        }

        btnVoiceSearch.setOnClickListener {
            startVoiceSearch()
        }

        btnSearch.setOnClickListener {
            performSearch()
        }

        etSearch.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || isEnter) {
                performSearch()
                true
            } else {
                false
            }
        }

        btnFilterAll.setOnClickListener { applyFilter(QualityFilter.ALL) }
        btnFilter4k.setOnClickListener { applyFilter(QualityFilter.UHD_4K) }
        btnFilter1080.setOnClickListener { applyFilter(QualityFilter.FHD_1080) }
        btnFilter720.setOnClickListener { applyFilter(QualityFilter.HD_720) }
        btnFilterHdr.setOnClickListener { applyFilter(QualityFilter.HDR) }

        btnFilterDub.setOnClickListener {
            onlyDubReleases = !onlyDubReleases
            storage.onlyDubReleases = onlyDubReleases
            updateFilterChipsUi()
            renderFilteredResults(focusFirst = false)
        }

        btnFilterNoCam.setOnClickListener {
            hideCamReleases = !hideCamReleases
            storage.hideCamReleases = hideCamReleases
            updateFilterChipsUi()
            renderFilteredResults(focusFirst = false)
        }

        btnFilterLiveSeeds.setOnClickListener {
            onlyLiveSeeds = !onlyLiveSeeds
            storage.onlyLiveSeeds = onlyLiveSeeds
            updateFilterChipsUi()
            renderFilteredResults(focusFirst = false)
        }

        btnSort.setOnClickListener {
            currentSort = when (currentSort) {
                SortMode.SEEDS -> SortMode.SIZE
                SortMode.SIZE -> SortMode.DATE
                SortMode.DATE -> SortMode.SEEDS
            }
            btnSort.text = when (currentSort) {
                SortMode.SEEDS -> getString(R.string.sort_seeds)
                SortMode.SIZE -> getString(R.string.sort_size)
                SortMode.DATE -> getString(R.string.sort_date)
            }
            renderFilteredResults(focusFirst = false)
        }
    }

    private fun toggleFavoriteFromHistoryEntry(entry: WatchHistoryEntry): Boolean {
        val item = TorrentItem(
            title = entry.title,
            magnet = entry.link
        )
        val added = storage.toggleFavoriteTorrent(item)
        refreshHomeShelves()
        Toast.makeText(
            this,
            if (added) "★ Добавлено в избранное" else "Убрано из избранного",
            Toast.LENGTH_SHORT
        ).show()
        return added
    }

    private fun showShelfActionDialog(
        title: String,
        subtitle: String,
        deleteOneLabel: String,
        clearAllLabel: String,
        extraActionLabel: String? = null,
        onExtraAction: (() -> Unit)? = null,
        onDeleteOne: () -> Unit,
        onClearAll: () -> Unit
    ) {
        savedListsDialogHelper.showShelfActionDialog(
            title = title,
            subtitle = subtitle,
            deleteOneLabel = deleteOneLabel,
            clearAllLabel = clearAllLabel,
            extraActionLabel = extraActionLabel,
            onExtraAction = onExtraAction,
            onDeleteOne = onDeleteOne,
            onClearAll = onClearAll
        )
    }

    private fun updateDpadFocusRoutes() {
        val filtersVisible = layoutFilters.visibility == View.VISIBLE
        val resultsVisible = rvResults.visibility == View.VISIBLE
        val tmdbSearchVisible = layoutTmdbSearchResults.visibility == View.VISIBLE
        val recentVisible = rvRecentSearches.visibility == View.VISIBLE
        val homeVisible = scrollHomeShelves.visibility == View.VISIBLE

        if (filtersVisible) {
            etSearch.nextFocusDownId = R.id.btnFilterAll
            btnClearSearch.nextFocusDownId = R.id.btnFilterAll
            btnVoiceSearch.nextFocusDownId = R.id.btnFilterLiveSeeds
            btnSearch.nextFocusDownId = R.id.btnSort

            val filterDown = when {
                tmdbSearchVisible -> R.id.rvTmdbSearchResults
                resultsVisible -> R.id.rvResults
                else -> View.NO_ID
            }
            btnFilterAll.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilterAll
            btnFilter4k.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilter4k
            btnFilter1080.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilter1080
            btnFilter720.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilter720
            btnFilterHdr.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilterHdr
            btnFilterDub.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilterDub
            btnFilterNoCam.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilterNoCam
            btnFilterLiveSeeds.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnFilterLiveSeeds
            btnSort.nextFocusDownId = if (filterDown != View.NO_ID) filterDown else R.id.btnSort

            if (tmdbSearchVisible) {
                rvTmdbSearchResults.nextFocusUpId = R.id.btnFilterAll
                rvTmdbSearchResults.nextFocusDownId = if (resultsVisible) R.id.rvResults else View.NO_ID
                rvResults.nextFocusUpId = R.id.rvTmdbSearchResults
            } else {
                rvResults.nextFocusUpId = R.id.btnFilterAll
            }
        } else {
            val sections = mutableListOf<View>()
            if (recentVisible) sections.add(rvRecentSearches)
            if (tmdbSearchVisible) sections.add(rvTmdbSearchResults)
            if (homeVisible) {
                if (layoutTmdbNotice.visibility == View.VISIBLE) sections.add(layoutTmdbNotice)
                if (rvGenreFilter.visibility == View.VISIBLE) sections.add(rvGenreFilter)
                if (layoutDailyTopHeader.visibility == View.VISIBLE && btnRefreshDailyTop.visibility == View.VISIBLE) {
                    sections.add(btnRefreshDailyTop)
                }
                if (rvTmdbDailyTop.visibility == View.VISIBLE) sections.add(rvTmdbDailyTop)
                if (rvTmdbTrending.visibility == View.VISIBLE) sections.add(rvTmdbTrending)
                if (rvTmdbNowPlaying.visibility == View.VISIBLE) sections.add(rvTmdbNowPlaying)
                if (rvTmdbSeries.visibility == View.VISIBLE) sections.add(rvTmdbSeries)
                if (rvTorrentTrending.visibility == View.VISIBLE) sections.add(rvTorrentTrending)
                if (rvTorrentNew.visibility == View.VISIBLE) sections.add(rvTorrentNew)
                if (rvTorrentSeries.visibility == View.VISIBLE) sections.add(rvTorrentSeries)
                if (rvFavorites.visibility == View.VISIBLE) sections.add(rvFavorites)
                if (rvHistory.visibility == View.VISIBLE) sections.add(rvHistory)
            }

            val firstId = sections.firstOrNull()?.id ?: View.NO_ID
            etSearch.nextFocusDownId = if (firstId != View.NO_ID) firstId else R.id.etSearch
            btnClearSearch.nextFocusDownId = if (firstId != View.NO_ID) firstId else R.id.btnClearSearch
            btnVoiceSearch.nextFocusDownId = if (firstId != View.NO_ID) firstId else R.id.btnVoiceSearch
            btnSearch.nextFocusDownId = if (firstId != View.NO_ID) firstId else R.id.btnSearch

            for (idx in sections.indices) {
                val cur = sections[idx]
                cur.nextFocusUpId = if (idx == 0) R.id.etSearch else sections[idx - 1].id
                cur.nextFocusDownId = if (idx + 1 < sections.size) sections[idx + 1].id else View.NO_ID
            }
        }
    }

    private fun updateClearSearchButtonUi() {
        val hasText = etSearch.text?.isNotEmpty() == true
        btnClearSearch.visibility = if (hasText) View.VISIBLE else View.GONE
        if (hasText) {
            etSearch.nextFocusRightId = R.id.btnClearSearch
            btnClearSearch.nextFocusLeftId = R.id.etSearch
            btnClearSearch.nextFocusRightId = R.id.btnVoiceSearch
            btnVoiceSearch.nextFocusLeftId = R.id.btnClearSearch
        } else {
            etSearch.nextFocusRightId = R.id.btnVoiceSearch
            btnVoiceSearch.nextFocusLeftId = R.id.etSearch
        }
    }

    private fun handleToggleFavoriteTorrent(item: TorrentItem) {
        val added = storage.toggleFavoriteTorrent(item)
        refreshFavoritesAcrossUi()
        Toast.makeText(
            this,
            if (added) "★ Добавлено в избранное" else "Удалено из избранного",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun refreshFavoritesAcrossUi() {
        updateFavoriteButtonUi()
        adapter.notifyDataSetChanged()
        torrentTrendingAdapter.notifyDataSetChanged()
        torrentNewAdapter.notifyDataSetChanged()
        torrentSeriesAdapter.notifyDataSetChanged()
        if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
            refreshHomeShelves()
        }
    }

    private fun showTorrentShowcaseActionDialog(item: TorrentItem) {
        savedListsDialogHelper.showTorrentShowcaseActionDialog(item)
    }

    private fun showFavoritesDialog() {
        savedListsDialogHelper.showFavoritesDialog()
    }

    private fun updateWatchlistButtonUi() {
        val count = storage.getWatchlist().size
        btnWatchlist.text = if (count > 0) {
            "${getString(R.string.btn_watchlist_header)} ($count)"
        } else {
            getString(R.string.btn_watchlist_header)
        }
    }

    private fun showWatchlistDialog() {
        savedListsDialogHelper.showWatchlistDialog()
    }

    private fun showHistoryDialog() {
        savedListsDialogHelper.showHistoryDialog()
    }

    private fun loadTmdbShowcase(force: Boolean) {
        if (!storage.showTmdbShowcase) {
            tmdbLoadJob?.cancel()
            dailyTopJob?.cancel()
            runtimeBatchJob?.cancel()
            tmdbIsLoading = false
            dailyTopLoading = false
            dailyTopItems = emptyList()
            tmdbShelves = null
            torrentShelves = null
            tmdbLoadedOnce = false
            if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                refreshHomeShelves()
            }
            return
        }

        val provider = storage.catalogProvider
        if (storage.activeCatalogRequiresKey() && storage.activeCatalogKey().isBlank()) {
            tmdbLoadJob?.cancel()
            tmdbIsLoading = false
            tmdbShelves = null
            torrentShelves = null
            tmdbLoadedOnce = false
            if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                refreshHomeShelves()
            }
            return
        }

        val alreadyLoaded = if (provider == StorageManager.CATALOG_PROVIDER_TORRENTS) {
            torrentShelves?.hasAnyItems() == true
        } else {
            tmdbShelves?.hasAnyItems() == true
        }
        if (!force && tmdbLoadedOnce && alreadyLoaded) {
            return
        }

        tmdbLoadJob?.cancel()
        tmdbIsLoading = true
        if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
            refreshHomeShelves()
        }

        val providerName = storage.activeCatalogName()
        catalogFallbackNotice = null
        tmdbLoadJob = uiScope.launch {
            if (provider == StorageManager.CATALOG_PROVIDER_TORRENTS) {
                val shelves = torrentShowcaseClient.fetchShelves()
                tmdbIsLoading = false
                tmdbLoadedOnce = true
                tmdbShelves = null
                torrentShelves = shelves
                if (!shelves.error.isNullOrBlank()) {
                    AppLogger.w("Catalog", "Ошибка витрины торрентов: ${shelves.error}")
                }
            } else if (provider == StorageManager.CATALOG_PROVIDER_KINOPOISK) {
                val kpShelves = if (storage.kinopoiskApiKey.isNotBlank()) {
                    kinopoiskClient.fetchShelves()
                } else {
                    CatalogShelves(emptyList(), emptyList(), emptyList(), "Не указан основной ключ")
                }
                if (kpShelves.hasAnyItems()) {
                    tmdbIsLoading = false
                    tmdbLoadedOnce = true
                    torrentShelves = null
                    tmdbShelves = kpShelves
                } else {
                    val kpErr = kpShelves.error ?: "нет ответа"
                    AppLogger.w("Catalog", "Кинопоиск недоступен ($kpErr), пробуем авто-резерв витрины")
                    var fallbackApplied = false
                    if (storage.kinopoiskDevApiKey.isNotBlank()) {
                        val fbKpDev = kinopoiskDevClient.fetchShelves()
                        if (fbKpDev.hasAnyItems()) {
                            tmdbShelves = fbKpDev
                            torrentShelves = null
                            catalogFallbackNotice = if (storage.kinopoiskApiKey.isNotBlank()) {
                                "Кинопоиск недоступен ($kpErr) • запасной источник kinopoisk.dev"
                            } else {
                                null
                            }
                            fallbackApplied = true
                            AppLogger.i("Catalog", "Витрина загружена через запасной источник kinopoisk.dev")
                        }
                    }
                    if (!fallbackApplied && storage.tmdbApiKey.isNotBlank()) {
                        val fbTmdb = tmdbClient.fetchShelves()
                        if (fbTmdb.hasAnyItems()) {
                            tmdbShelves = fbTmdb
                            torrentShelves = null
                            catalogFallbackNotice = "Кинопоиск недоступен ($kpErr) • резервная витрина TMDB"
                            fallbackApplied = true
                        }
                    }
                    if (!fallbackApplied && (storage.usePublicJacRed || storage.customParserUrl.isNotBlank())) {
                        val fbTorrents = torrentShowcaseClient.fetchShelves()
                        if (fbTorrents.hasAnyItems()) {
                            tmdbShelves = null
                            torrentShelves = fbTorrents
                            catalogFallbackNotice = "Кинопоиск недоступен ($kpErr) • резервная витрина торрентов"
                            fallbackApplied = true
                        }
                    }
                    if (!fallbackApplied) {
                        tmdbShelves = kpShelves
                        torrentShelves = null
                    }
                    tmdbIsLoading = false
                    tmdbLoadedOnce = true
                }
            } else {
                val shelves = tmdbClient.fetchShelves()
                tmdbIsLoading = false
                tmdbLoadedOnce = true
                torrentShelves = null
                tmdbShelves = shelves
                if (!shelves.error.isNullOrBlank()) {
                    AppLogger.w("Catalog", "Ошибка загрузки витрины ($providerName): ${shelves.error}")
                }
            }
            if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                refreshHomeShelves()
            }
            tmdbShelves?.let { loaded ->
                enrichVisibleCatalogRuntimes(loaded.trending.take(8) + loaded.nowPlaying.take(8) + loaded.popularSeries.take(6))
            }
        }
        loadDailyTopShowcase(forceReroll = false)
    }

    private data class CatalogEnrichedMeta(
        val runtimeMinutes: Int = 0,
        val bestQuality: String = "",
        val bestSeeds: Int = 0,
        val bestPeers: Int = 0
    )

    private fun applyCachedMeta(items: List<CatalogItem>): List<CatalogItem> {
        if (items.isEmpty() || catalogMetaCache.isEmpty()) return items
        return items.map { item ->
            val cached = catalogMetaCache[item.stableKey()]
            if (cached == null) {
                item
            } else {
                item.copy(
                    runtimeMinutes = if (item.runtimeMinutes > 0) item.runtimeMinutes else cached.runtimeMinutes,
                    bestQuality = item.bestQuality.ifBlank { cached.bestQuality },
                    bestSeeds = if (item.bestSeeds > 0) item.bestSeeds else cached.bestSeeds,
                    bestPeers = if (item.bestPeers > 0) item.bestPeers else cached.bestPeers
                )
            }
        }
    }

    private fun broadcastCatalogMetadataUpdate(key: String, meta: CatalogEnrichedMeta) {
        tmdbDailyAdapter.updateItemMetadata(key, meta.runtimeMinutes, meta.bestQuality, meta.bestSeeds, meta.bestPeers)
        tmdbTrendingAdapter.updateItemMetadata(key, meta.runtimeMinutes, meta.bestQuality, meta.bestSeeds, meta.bestPeers)
        tmdbNowPlayingAdapter.updateItemMetadata(key, meta.runtimeMinutes, meta.bestQuality, meta.bestSeeds, meta.bestPeers)
        tmdbSeriesAdapter.updateItemMetadata(key, meta.runtimeMinutes, meta.bestQuality, meta.bestSeeds, meta.bestPeers)
        tmdbSearchAdapter.updateItemMetadata(key, meta.runtimeMinutes, meta.bestQuality, meta.bestSeeds, meta.bestPeers)
    }

    private fun enrichVisibleCatalogRuntimes(items: List<CatalogItem>) {
        if (items.isEmpty() || storage.tmdbApiKey.isBlank()) return
        runtimeBatchJob?.cancel()
        runtimeBatchJob = uiScope.launch {
            val pending = items
                .filter { it.source == "tmdb" && it.id > 0 && it.runtimeMinutes <= 0 }
                .distinctBy { it.stableKey() }
                .filter { (catalogMetaCache[it.stableKey()]?.runtimeMinutes ?: 0) <= 0 }
            for (batch in pending.chunked(4)) {
                coroutineScope {
                    batch.map { item ->
                        async(Dispatchers.IO) {
                            val mins = runCatching {
                                tmdbClient.fetchRuntimeMinutes(item.id, item.isSeries())
                            }.getOrDefault(0)
                            item.stableKey() to mins
                        }
                    }.awaitAll()
                }.forEach { (key, mins) ->
                    if (mins > 0) {
                        val prev = catalogMetaCache[key] ?: CatalogEnrichedMeta()
                        val updated = prev.copy(runtimeMinutes = mins)
                        catalogMetaCache[key] = updated
                        broadcastCatalogMetadataUpdate(key, updated)
                    }
                }
            }
        }
    }

    private fun scheduleCatalogItemEnrichment(item: CatalogItem) {
        val key = item.stableKey()
        val cached = catalogMetaCache[key]
        val hasRuntime = item.runtimeMinutes > 0 || (cached?.runtimeMinutes ?: 0) > 0
        val hasStats = item.hasTorrentStats() || ((cached?.bestSeeds ?: 0) > 0)
        if (hasRuntime && hasStats) return
        if (catalogMetaInFlight.contains(key)) return

        focusEnrichJob?.cancel()
        focusEnrichJob = uiScope.launch {
            delay(380L)
            if (!catalogMetaInFlight.add(key)) return@launch
            try {
                val enriched = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val runtimeDef = async {
                            if (hasRuntime) {
                                item.runtimeMinutes.takeIf { it > 0 } ?: (cached?.runtimeMinutes ?: 0)
                            } else if (item.source == "tmdb" && item.id > 0) {
                                runCatching { tmdbClient.fetchRuntimeMinutes(item.id, item.isSeries()) }.getOrDefault(0)
                            } else if (item.source == KinopoiskClient.SOURCE_ID && item.id > 0) {
                                runCatching { kinopoiskClient.fetchFilmDetails(item.id)?.runtimeMinutes ?: 0 }.getOrDefault(0)
                            } else {
                                0
                            }
                        }
                        val torrentDef = async {
                            if (hasStats) {
                                Triple(
                                    item.bestQuality.ifBlank { cached?.bestQuality.orEmpty() },
                                    if (item.bestSeeds > 0) item.bestSeeds else (cached?.bestSeeds ?: 0),
                                    if (item.bestPeers > 0) item.bestPeers else (cached?.bestPeers ?: 0)
                                )
                            } else {
                                findBestLiveTorrentStats(item)
                            }
                        }
                        val mins = runtimeDef.await()
                        val (qual, seeds, peers) = torrentDef.await()
                        CatalogEnrichedMeta(
                            runtimeMinutes = mins,
                            bestQuality = qual,
                            bestSeeds = seeds,
                            bestPeers = peers
                        )
                    }
                }
                val prev = catalogMetaCache[key] ?: CatalogEnrichedMeta()
                val merged = CatalogEnrichedMeta(
                    runtimeMinutes = if (enriched.runtimeMinutes > 0) enriched.runtimeMinutes else prev.runtimeMinutes,
                    bestQuality = enriched.bestQuality.ifBlank { prev.bestQuality },
                    bestSeeds = if (enriched.bestSeeds > 0) enriched.bestSeeds else prev.bestSeeds,
                    bestPeers = if (enriched.bestPeers > 0) enriched.bestPeers else prev.bestPeers
                )
                catalogMetaCache[key] = merged
                broadcastCatalogMetadataUpdate(key, merged)
            } finally {
                catalogMetaInFlight.remove(key)
            }
        }
    }

    private suspend fun findBestLiveTorrentStats(item: CatalogItem): Triple<String, Int, Int> {
        val resp = runCatching { searchEngine.search(item.torrentSearchQuery(), preferredYear = item.year) }.getOrNull()
        var list = resp?.items.orEmpty()
        if (list.isEmpty()) {
            val altQuery = item.title.trim()
            if (altQuery.isNotBlank() && !altQuery.equals(item.torrentSearchQuery(), ignoreCase = true)) {
                list = runCatching { searchEngine.search(altQuery).items }.getOrDefault(emptyList())
            }
        }
        val live = list.filter { it.seeds > 0 && it.playableLink.isNotBlank() && !it.isCamRelease() }
        if (live.isEmpty()) return Triple("", 0, 0)

        val qualityRank: (String) -> Int = { q ->
            when {
                q.equals("4K", ignoreCase = true) -> 4
                q.equals("1080p", ignoreCase = true) -> 3
                q.equals("720p", ignoreCase = true) -> 2
                else -> 1
            }
        }
        val best = live.maxWithOrNull(
            compareBy<TorrentItem> { it.seeds >= 5 }
                .thenBy { qualityRank(it.quality) }
                .thenBy { it.seeds }
        ) ?: return Triple("", 0, 0)
        val maxSeeds = live.maxOf { it.seeds }
        val peersVal = maxOf(best.peers, maxSeeds)
        return Triple(best.quality.ifBlank { "HD" }, maxSeeds, peersVal)
    }

    private fun todayDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun loadDailyTopShowcase(forceReroll: Boolean = false) {
        if (!storage.showTmdbShowcase || storage.tmdbApiKey.isBlank()) {
            dailyTopJob?.cancel()
            dailyTopLoading = false
            dailyTopItems = emptyList()
            return
        }
        val dateKey = todayDateKey()
        if (!forceReroll) {
            val cachedToday = storage.getDailyTopMovies(dateKey)
            if (cachedToday.size >= 6) {
                dailyTopItems = cachedToday.take(8)
                for (it in dailyTopItems) {
                    catalogMetaCache[it.stableKey()] = CatalogEnrichedMeta(
                        runtimeMinutes = it.runtimeMinutes,
                        bestQuality = it.bestQuality,
                        bestSeeds = it.bestSeeds,
                        bestPeers = it.bestPeers
                    )
                }
                dailyTopLoading = false
                if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                    refreshHomeShelves()
                }
                return
            }
        }

        dailyTopJob?.cancel()
        dailyTopLoading = true
        if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
            refreshHomeShelves()
        }

        dailyTopJob = uiScope.launch {
            val seed = if (forceReroll) {
                System.currentTimeMillis()
            } else {
                dateKey.hashCode().toLong() * 31L + 7919L
            }

            val candidates = tmdbClient.fetchDailyTopCandidates(seed)
            val strictVerified = mutableListOf<CatalogItem>()
            val softVerified = mutableListOf<CatalogItem>()

            val batches = candidates.chunked(2)
            for ((batchIdx, batch) in batches.withIndex()) {
                if (strictVerified.size >= 8) break
                if (batchIdx > 0) {
                    delay(350L)
                }
                val batchChecked = coroutineScope {
                    batch.map { cand ->
                        async(Dispatchers.IO) {
                            val (qual, seeds, peers) = findBestLiveTorrentStats(cand)
                            if (seeds <= 0) return@async null
                            val mins = runCatching {
                                tmdbClient.fetchRuntimeMinutes(cand.id, false)
                            }.getOrDefault(0)
                            cand.copy(
                                runtimeMinutes = mins,
                                bestQuality = qual,
                                bestSeeds = seeds,
                                bestPeers = peers
                            )
                        }
                    }.awaitAll().filterNotNull()
                }
                for (verified in batchChecked) {
                    if (verified.bestSeeds >= 3) {
                        strictVerified.add(verified)
                    } else {
                        softVerified.add(verified)
                    }
                    if (strictVerified.size >= 8) break
                }
            }

            val finalPick = (strictVerified + softVerified)
                .distinctBy { it.id }
                .take(8)

            dailyTopLoading = false
            if (finalPick.isNotEmpty()) {
                dailyTopItems = finalPick
                storage.saveDailyTopMovies(dateKey, finalPick)
                for (it in finalPick) {
                    catalogMetaCache[it.stableKey()] = CatalogEnrichedMeta(
                        runtimeMinutes = it.runtimeMinutes,
                        bestQuality = it.bestQuality,
                        bestSeeds = it.bestSeeds,
                        bestPeers = it.bestPeers
                    )
                }
                AppLogger.i("Catalog", "Случайный топ дня ($dateKey): подобрано ${finalPick.size} фильмов с сидами")
            } else if (forceReroll) {
                Toast.makeText(this@MainActivity, "Не удалось подобрать фильмы с живыми сидами", Toast.LENGTH_SHORT).show()
            }

            if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                refreshHomeShelves()
            }
        }
    }

    private fun showMovieDetailsDialog(item: CatalogItem) {
        movieDetailsDialogHelper.showMovieDetailsDialog(item)
    }

    private fun extractSpokenQuery(data: Intent?): String {
        if (data == null) return ""
        val listResult = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull { !it.isNullOrBlank() }
            ?.trim()
        if (!listResult.isNullOrBlank()) return listResult

        val arrResult = data.getStringArrayExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull { !it.isNullOrBlank() }
            ?.trim()
        if (!arrResult.isNullOrBlank()) return arrResult

        val queryExtra = data.getStringExtra(SearchManager.QUERY)
            ?: data.getStringExtra("query")
            ?: data.getStringExtra(Intent.EXTRA_TEXT)
        return queryExtra?.trim().orEmpty()
    }

    private fun applySpokenQuery(spoken: String) {
        val clean = spoken.trim()
        if (clean.isBlank()) return
        etSearch.setText(clean)
        etSearch.setSelection(clean.length)
        updateClearSearchButtonUi()
        updateFavoriteButtonUi()
        performSearch()
    }

    private fun releaseVoiceRecognizer() {
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching { voiceDialog?.dismiss() }
        voiceDialog = null
    }

    private fun startVoiceSearch() {
        hideKeyboard()
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startInAppSpeechRecognizer()
            } else {
                voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            launchSystemVoiceActivity()
        }
    }

    private fun startInAppSpeechRecognizer() {
        releaseVoiceRecognizer()

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_voice_search)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.56).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )

        val tvStatus = dialog.findViewById<TextView>(R.id.tvVoiceStatus)
        val tvPartial = dialog.findViewById<TextView>(R.id.tvVoicePartial)
        val btnRetry = dialog.findViewById<TextView>(R.id.btnVoiceRetry)
        val btnCancel = dialog.findViewById<TextView>(R.id.btnVoiceCancel)

        var lastPartialText = ""
        var finished = false

        val recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        if (recognizer == null) {
            launchSystemVoiceActivity()
            return
        }
        speechRecognizer = recognizer
        voiceDialog = dialog

        fun beginListening() {
            lastPartialText = ""
            finished = false
            btnRetry.visibility = View.GONE
            tvStatus.text = getString(R.string.voice_listening)
            tvPartial.text = getString(R.string.voice_prompt)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            }
            runCatching { recognizer.startListening(intent) }.onFailure { err ->
                AppLogger.w("Voice", "Ошибка запуска SpeechRecognizer: ${err.message}")
                releaseVoiceRecognizer()
                launchSystemVoiceActivity()
            }
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                tvStatus.text = getString(R.string.voice_listening)
            }

            override fun onBeginningOfSpeech() {
                tvStatus.text = "Слушаю…"
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                tvStatus.text = "Распознавание…"
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { !it.isNullOrBlank() }
                    ?.trim()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    lastPartialText = partial
                    tvPartial.text = partial
                }
            }

            override fun onResults(results: Bundle?) {
                if (finished) return
                finished = true
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { !it.isNullOrBlank() }
                    ?.trim()
                    .orEmpty()
                    .ifBlank { lastPartialText }

                releaseVoiceRecognizer()
                if (spoken.isNotBlank()) {
                    applySpokenQuery(spoken)
                } else {
                    Toast.makeText(this@MainActivity, getString(R.string.voice_no_match), Toast.LENGTH_SHORT).show()
                }
            }

            override fun onError(error: Int) {
                if (finished) return
                if (lastPartialText.isNotBlank()) {
                    finished = true
                    val captured = lastPartialText
                    releaseVoiceRecognizer()
                    applySpokenQuery(captured)
                    return
                }
                AppLogger.w("Voice", "SpeechRecognizer error code=$error")
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                    error == SpeechRecognizer.ERROR_CLIENT
                ) {
                    releaseVoiceRecognizer()
                    launchSystemVoiceActivity()
                    return
                }
                tvStatus.text = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Речь не распознана"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Микрофон не услышал фразу"
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет связи со службой речи"
                    SpeechRecognizer.ERROR_AUDIO -> "Ошибка микрофона"
                    else -> "Не удалось распознать"
                }
                btnRetry.visibility = View.VISIBLE
                btnRetry.requestFocus()
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        btnRetry.setOnClickListener { beginListening() }
        btnCancel.setOnClickListener { releaseVoiceRecognizer() }
        dialog.setOnCancelListener { releaseVoiceRecognizer() }

        dialog.show()
        SystemUiHelper.applyImmersiveToDialog(dialog)
        btnCancel.requestFocus()
        beginListening()
    }

    private fun launchSystemVoiceActivity() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt))
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        }
        val handler = intent.resolveActivity(packageManager)
        if (handler == null) {
            Toast.makeText(this, getString(R.string.voice_unavailable), Toast.LENGTH_LONG).show()
            return
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.voice_unavailable), Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.voice_unavailable), Toast.LENGTH_LONG).show()
        }
    }

    private fun updateFavoriteButtonUi() {
        val count = storage.getFavoriteTorrents().size
        btnFavorites.text = if (count > 0) "★ Избранное ($count)" else getString(R.string.btn_favorites_header)
    }

    private fun onShowcaseGenreSelected(genre: String?) {
        val normalized = genre?.trim()?.takeIf { it.isNotBlank() }
        if (selectedShowcaseGenre.equals(normalized, ignoreCase = true)) {
            if (normalized != null) {
                selectedShowcaseGenre = null
                genreDiscoverJob?.cancel()
                genreDiscoverItems = emptyList()
                refreshHomeShelves()
            }
            return
        }
        selectedShowcaseGenre = normalized
        genreDiscoverJob?.cancel()
        genreDiscoverItems = emptyList()
        refreshHomeShelves()

        if (normalized != null && storage.tmdbApiKey.isNotBlank()) {
            genreDiscoverJob = uiScope.launch {
                val extra = tmdbClient.fetchByGenre(normalized)
                if (selectedShowcaseGenre.equals(normalized, ignoreCase = true) && extra.isNotEmpty()) {
                    genreDiscoverItems = extra
                    if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                        refreshHomeShelves()
                    }
                }
            }
        }
    }

    private fun collectShowcaseGenres(shelves: CatalogShelves): List<String> {
        val counts = LinkedHashMap<String, Int>()
        val all = dailyTopItems + shelves.trending + shelves.nowPlaying + shelves.popularSeries
        for (item in all) {
            for (g in item.genreNames) {
                val clean = g.trim().replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
                if (clean.isNotBlank()) {
                    counts[clean] = (counts[clean] ?: 0) + 1
                }
            }
        }
        val preferredOrder = listOf(
            "Боевик", "Комедия", "Фантастика", "Триллер", "Драма",
            "Приключения", "Ужасы", "Детектив", "Криминал", "Фэнтези",
            "Мультфильм", "Мелодрама", "Семейный", "Военный", "История"
        )
        val result = LinkedHashSet<String>()
        for (pref in preferredOrder) {
            if (counts.keys.any { it.equals(pref, ignoreCase = true) }) {
                val exact = counts.keys.first { it.equals(pref, ignoreCase = true) }
                result.add(exact)
            }
        }
        counts.entries
            .sortedByDescending { it.value }
            .forEach { (name, _) -> result.add(name) }
        return result.take(14)
    }

    private fun filterBySelectedGenre(items: List<CatalogItem>): List<CatalogItem> {
        val active = selectedShowcaseGenre ?: return items
        return items.filter { item ->
            item.genreNames.any { it.equals(active, ignoreCase = true) }
        }
    }

    private fun hideAllShowcaseShelves() {
        rvGenreFilter.visibility = View.GONE
        layoutDailyTopHeader.visibility = View.GONE
        rvTmdbDailyTop.visibility = View.GONE
        tvTmdbTrendingHeader.visibility = View.GONE
        rvTmdbTrending.visibility = View.GONE
        tvTmdbNowPlayingHeader.visibility = View.GONE
        rvTmdbNowPlaying.visibility = View.GONE
        tvTmdbSeriesHeader.visibility = View.GONE
        rvTmdbSeries.visibility = View.GONE
        tvTorrentTrendingHeader.visibility = View.GONE
        rvTorrentTrending.visibility = View.GONE
        tvTorrentNewHeader.visibility = View.GONE
        rvTorrentNew.visibility = View.GONE
        tvTorrentSeriesHeader.visibility = View.GONE
        rvTorrentSeries.visibility = View.GONE
    }

    private fun refreshHomeShelves() {
        val recents = storage.getRecentSearches()
        val favs = storage.getFavoriteTorrents()
        val history = storage.getWatchHistory()

        if (recents.isNotEmpty()) {
            rvRecentSearches.visibility = View.VISIBLE
            recentSearchAdapter.submitList(recents)
        } else {
            rvRecentSearches.visibility = View.GONE
        }

        val showcaseEnabled = storage.showTmdbShowcase
        val provider = storage.catalogProvider
        val isTorrentMode = provider == StorageManager.CATALOG_PROVIDER_TORRENTS
        var hasShowcaseContent = false

        hideAllShowcaseShelves()

        if (!showcaseEnabled) {
            layoutTmdbNotice.visibility = View.GONE
        } else if (storage.activeCatalogRequiresKey() && storage.activeCatalogKey().isBlank()) {
            layoutTmdbNotice.visibility = View.VISIBLE
            progressTmdb.visibility = View.GONE
            tvTmdbNotice.text = "Витрина (${storage.activeCatalogName()}): укажите API-ключ в Настройках или переключитесь на «Торренты (без VPN)»"
            hasShowcaseContent = true
        } else if (tmdbIsLoading &&
            ((isTorrentMode && torrentShelves?.hasAnyItems() != true) ||
                (!isTorrentMode && tmdbShelves?.hasAnyItems() != true))
        ) {
            layoutTmdbNotice.visibility = View.VISIBLE
            progressTmdb.visibility = View.VISIBLE
            tvTmdbNotice.text = "Загрузка витрины (${storage.activeCatalogName()})…"
            hasShowcaseContent = true
        } else if (isTorrentMode || (torrentShelves?.hasAnyItems() == true && tmdbShelves?.hasAnyItems() != true)) {
            val tShelves = torrentShelves
            if (tShelves != null && tShelves.hasAnyItems()) {
                val fbNote = catalogFallbackNotice
                if (!fbNote.isNullOrBlank()) {
                    layoutTmdbNotice.visibility = View.VISIBLE
                    progressTmdb.visibility = View.GONE
                    tvTmdbNotice.text = "$fbNote • OK — повторить"
                } else {
                    layoutTmdbNotice.visibility = View.GONE
                }
                hasShowcaseContent = true

                if (dailyTopItems.isNotEmpty() || dailyTopLoading) {
                    layoutDailyTopHeader.visibility = View.VISIBLE
                    progressDailyTop.visibility = if (dailyTopLoading) View.VISIBLE else View.GONE
                    btnRefreshDailyTop.visibility = if (dailyTopLoading) View.GONE else View.VISIBLE
                    if (dailyTopItems.isNotEmpty()) {
                        rvTmdbDailyTop.visibility = View.VISIBLE
                        tmdbDailyAdapter.submitList(applyCachedMeta(dailyTopItems))
                    } else {
                        rvTmdbDailyTop.visibility = View.GONE
                    }
                }
                if (tShelves.popularMovies.isNotEmpty()) {
                    tvTorrentTrendingHeader.visibility = View.VISIBLE
                    rvTorrentTrending.visibility = View.VISIBLE
                    torrentTrendingAdapter.submitList(tShelves.popularMovies)
                }
                if (tShelves.newestMovies.isNotEmpty()) {
                    tvTorrentNewHeader.visibility = View.VISIBLE
                    rvTorrentNew.visibility = View.VISIBLE
                    torrentNewAdapter.submitList(tShelves.newestMovies)
                }
                if (tShelves.popularSeries.isNotEmpty()) {
                    tvTorrentSeriesHeader.visibility = View.VISIBLE
                    rvTorrentSeries.visibility = View.VISIBLE
                    torrentSeriesAdapter.submitList(tShelves.popularSeries)
                }
            } else if (tShelves != null && !tShelves.error.isNullOrBlank()) {
                layoutTmdbNotice.visibility = View.VISIBLE
                progressTmdb.visibility = View.GONE
                tvTmdbNotice.text = "Витрина торрентов недоступна: ${tShelves.error} • OK — повторить"
                hasShowcaseContent = true
            } else {
                layoutTmdbNotice.visibility = View.GONE
            }
        } else {
            val shelves = tmdbShelves
            if (shelves != null && shelves.hasAnyItems()) {
                val fbNote = catalogFallbackNotice
                if (!fbNote.isNullOrBlank()) {
                    layoutTmdbNotice.visibility = View.VISIBLE
                    progressTmdb.visibility = View.GONE
                    tvTmdbNotice.text = "$fbNote • OK — повторить"
                } else {
                    layoutTmdbNotice.visibility = View.GONE
                }
                hasShowcaseContent = true

                val availableGenres = collectShowcaseGenres(shelves)
                if (availableGenres.isNotEmpty()) {
                    if (selectedShowcaseGenre != null && availableGenres.none { it.equals(selectedShowcaseGenre, ignoreCase = true) }) {
                        selectedShowcaseGenre = null
                    }
                    rvGenreFilter.visibility = View.VISIBLE
                    genreFilterAdapter.submitGenres(availableGenres, selectedShowcaseGenre)
                }

                val activeGenre = selectedShowcaseGenre
                val filteredDaily = filterBySelectedGenre(dailyTopItems)
                val filteredTrending = run {
                    val baseList = filterBySelectedGenre(shelves.trending)
                    if (activeGenre != null && genreDiscoverItems.isNotEmpty()) {
                        (baseList + genreDiscoverItems).distinctBy { it.title.lowercase(Locale.ROOT) + "|" + it.year }
                    } else {
                        baseList
                    }
                }
                val filteredNow = filterBySelectedGenre(shelves.nowPlaying)
                val filteredSeries = filterBySelectedGenre(shelves.popularSeries)

                if (activeGenre == null && (dailyTopItems.isNotEmpty() || dailyTopLoading)) {
                    layoutDailyTopHeader.visibility = View.VISIBLE
                    progressDailyTop.visibility = if (dailyTopLoading) View.VISIBLE else View.GONE
                    btnRefreshDailyTop.visibility = if (dailyTopLoading) View.GONE else View.VISIBLE
                    if (dailyTopItems.isNotEmpty()) {
                        rvTmdbDailyTop.visibility = View.VISIBLE
                        tmdbDailyAdapter.submitList(applyCachedMeta(dailyTopItems))
                    } else {
                        rvTmdbDailyTop.visibility = View.GONE
                    }
                } else if (activeGenre != null && filteredDaily.isNotEmpty()) {
                    layoutDailyTopHeader.visibility = View.VISIBLE
                    progressDailyTop.visibility = View.GONE
                    btnRefreshDailyTop.visibility = View.GONE
                    rvTmdbDailyTop.visibility = View.VISIBLE
                    tmdbDailyAdapter.submitList(applyCachedMeta(filteredDaily))
                }

                tvTmdbTrendingHeader.text = if (activeGenre != null) {
                    "${getString(R.string.catalog_trending_title)} • $activeGenre"
                } else {
                    getString(R.string.catalog_trending_title)
                }
                if (filteredTrending.isNotEmpty()) {
                    tvTmdbTrendingHeader.visibility = View.VISIBLE
                    rvTmdbTrending.visibility = View.VISIBLE
                    tmdbTrendingAdapter.submitList(applyCachedMeta(filteredTrending))
                }

                tvTmdbNowPlayingHeader.text = if (activeGenre != null) {
                    "${getString(R.string.catalog_now_playing_title)} • $activeGenre"
                } else {
                    getString(R.string.catalog_now_playing_title)
                }
                if (filteredNow.isNotEmpty()) {
                    tvTmdbNowPlayingHeader.visibility = View.VISIBLE
                    rvTmdbNowPlaying.visibility = View.VISIBLE
                    tmdbNowPlayingAdapter.submitList(applyCachedMeta(filteredNow))
                }

                tvTmdbSeriesHeader.text = if (activeGenre != null) {
                    "${getString(R.string.catalog_series_title)} • $activeGenre"
                } else {
                    getString(R.string.catalog_series_title)
                }
                if (filteredSeries.isNotEmpty()) {
                    tvTmdbSeriesHeader.visibility = View.VISIBLE
                    rvTmdbSeries.visibility = View.VISIBLE
                    tmdbSeriesAdapter.submitList(applyCachedMeta(filteredSeries))
                }
            } else if (shelves != null && !shelves.error.isNullOrBlank()) {
                layoutTmdbNotice.visibility = View.VISIBLE
                progressTmdb.visibility = View.GONE
                tvTmdbNotice.text = "Витрина (${storage.activeCatalogName()}) недоступна: ${shelves.error} • OK — повторить"
                hasShowcaseContent = true
            } else {
                layoutTmdbNotice.visibility = View.GONE
            }
        }

        if (favs.isNotEmpty()) {
            tvFavoritesHeader.visibility = View.VISIBLE
            rvFavorites.visibility = View.VISIBLE
            favoriteTorrentAdapter.submitList(favs)
        } else {
            tvFavoritesHeader.visibility = View.GONE
            rvFavorites.visibility = View.GONE
        }

        if (history.isNotEmpty()) {
            tvHistoryHeader.visibility = View.VISIBLE
            rvHistory.visibility = View.VISIBLE
            historyAdapter.submitList(history)
        } else {
            tvHistoryHeader.visibility = View.GONE
            rvHistory.visibility = View.GONE
        }

        val hasShelves = hasShowcaseContent || favs.isNotEmpty() || history.isNotEmpty()
        scrollHomeShelves.visibility = if (hasShelves) View.VISIBLE else View.GONE
        layoutEmpty.visibility = if (hasShelves) View.GONE else View.VISIBLE
        if (!hasShelves) {
            progressSearch.visibility = View.GONE
            tvEmptyMessage.text = getString(R.string.empty_prompt)
        }
        updateDpadFocusRoutes()
    }

    private fun applyFilter(filter: QualityFilter) {
        currentFilter = filter
        updateFilterChipsUi()
        renderFilteredResults(focusFirst = false)
    }

    private fun updateFilterChipsUi() {
        if (hide4kReleases && currentFilter == QualityFilter.UHD_4K) {
            currentFilter = QualityFilter.ALL
        }
        btnFilter4k.visibility = if (hide4kReleases) View.GONE else View.VISIBLE
        if (hide4kReleases) {
            btnFilterAll.nextFocusRightId = R.id.btnFilter1080
            btnFilter1080.nextFocusLeftId = R.id.btnFilterAll
        } else {
            btnFilterAll.nextFocusRightId = R.id.btnFilter4k
            btnFilter1080.nextFocusLeftId = R.id.btnFilter4k
        }
        btnFilterAll.isSelected = currentFilter == QualityFilter.ALL
        btnFilter4k.isSelected = currentFilter == QualityFilter.UHD_4K
        btnFilter1080.isSelected = currentFilter == QualityFilter.FHD_1080
        btnFilter720.isSelected = currentFilter == QualityFilter.HD_720
        btnFilterHdr.isSelected = currentFilter == QualityFilter.HDR
        btnFilterDub.isSelected = onlyDubReleases
        btnFilterNoCam.isSelected = hideCamReleases
        btnFilterLiveSeeds.isSelected = onlyLiveSeeds
    }

    private fun renderFilteredResults(focusFirst: Boolean) {
        val filtered = allResults.filter { item ->
            val uhdOk = !hide4kReleases || !item.quality.equals("4K", ignoreCase = true)
            val qualityOk = when (currentFilter) {
                QualityFilter.ALL -> true
                QualityFilter.UHD_4K -> item.quality == "4K"
                QualityFilter.FHD_1080 -> item.quality == "1080p"
                QualityFilter.HD_720 -> item.quality == "720p"
                QualityFilter.HDR -> item.isHdr
            }
            val dubOk = !onlyDubReleases || isDubbedTorrent(item)
            val camOk = !hideCamReleases || !item.isCamRelease()
            val seedsOk = !onlyLiveSeeds || item.seeds > 0
            uhdOk && qualityOk && dubOk && camOk && seedsOk
        }

        val prefYear = activePreferredYear
        val sorted = when (currentSort) {
            SortMode.SEEDS -> if (prefYear.isNotEmpty()) {
                filtered.sortedWith(
                    compareByDescending<TorrentItem> { it.seeds > 0 && it.title.contains(prefYear) }
                        .thenByDescending { it.seeds }
                        .thenByDescending { it.createTime }
                        .thenByDescending { it.sizeBytes }
                )
            } else {
                filtered.sortedWith(
                    compareByDescending<TorrentItem> { it.seeds }
                        .thenByDescending { it.createTime }
                        .thenByDescending { it.sizeBytes }
                )
            }
            SortMode.SIZE -> filtered.sortedWith(
                compareByDescending<TorrentItem> { it.sizeBytes }
                    .thenByDescending { it.seeds }
            )
            SortMode.DATE -> filtered.sortedWith(
                compareByDescending<TorrentItem> { it.createTime }
                    .thenByDescending { it.seeds }
                    .thenByDescending { it.sizeBytes }
            )
        }

        adapter.submitList(sorted)
        tvSearchMeta.text = "Найдено: ${sorted.size}/${allResults.size} • $lastSourceName"

        if (sorted.isNotEmpty()) {
            rvResults.visibility = View.VISIBLE
            layoutEmpty.visibility = View.GONE
            updateDpadFocusRoutes()
            if (focusFirst) {
                rvResults.post {
                    rvResults.scrollToPosition(0)
                    rvResults.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                        ?: rvResults.getChildAt(0)?.requestFocus()
                }
            }
        } else {
            rvResults.visibility = View.GONE
            layoutEmpty.visibility = View.VISIBLE
            progressSearch.visibility = View.GONE
            tvEmptyMessage.text = getString(R.string.no_filtered_results)
            updateDpadFocusRoutes()
        }
    }

    private fun refreshTorrServeStatus(autoStart: Boolean, silentOnly: Boolean = false) {
        uiScope.launch {
            if (autoStart) {
                setStatusIndicator(R.color.status_warn, getString(R.string.status_starting))
            } else {
                setStatusIndicator(R.color.status_warn, getString(R.string.status_checking))
            }

            val version = if (autoStart) {
                torrServeStarter.ensureRunningSmart(
                    context = this@MainActivity,
                    allowUiFallback = !silentOnly
                )
            } else {
                torrServeClient.checkEcho()
            }

            if (version != null) {
                val shortVer = version.take(14)
                setStatusIndicator(R.color.status_ok, "TorrServe: $shortVer")
            } else {
                setStatusIndicator(R.color.status_err, getString(R.string.status_offline))
                if (autoStart && !silentOnly) {
                    Toast.makeText(
                        this@MainActivity,
                        "TorrServe не отвечает (${storage.torrServeUrl}). Убедитесь, что он установлен.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun setStatusIndicator(colorRes: Int, label: String) {
        viewStatusDot.setBackgroundColor(ContextCompat.getColor(this, colorRes))
        tvTorrServeStatus.text = label
    }

    private fun performSearch(fallbackQueries: List<String> = emptyList(), preferredYear: String = "") {
        val query = etSearch.text.toString().trim()
        if (query.isBlank()) {
            Toast.makeText(this, "Введите название фильма", Toast.LENGTH_SHORT).show()
            etSearch.requestFocus()
            return
        }

        hideKeyboard()
        storage.lastQuery = query
        storage.addRecentSearch(query)
        updateFavoriteButtonUi()

        searchJob?.cancel()
        tmdbSearchJob?.cancel()
        tmdbSearchAdapter.submitList(emptyList())
        layoutTmdbSearchResults.visibility = View.GONE

        if (storage.showTmdbShowcase && storage.activeCatalogRequiresKey() && storage.activeCatalogKey().isNotBlank()) {
            val useKinopoisk = storage.catalogProvider == StorageManager.CATALOG_PROVIDER_KINOPOISK
            tmdbSearchJob = uiScope.launch {
                val catalogMatches = if (useKinopoisk) {
                    val kpFound = if (storage.kinopoiskApiKey.isNotBlank()) kinopoiskClient.searchMovies(query) else emptyList()
                    if (kpFound.isNotEmpty()) {
                        kpFound
                    } else {
                        val kpDevFound = if (storage.kinopoiskDevApiKey.isNotBlank()) kinopoiskDevClient.searchMovies(query) else emptyList()
                        when {
                            kpDevFound.isNotEmpty() -> kpDevFound
                            storage.tmdbApiKey.isNotBlank() -> tmdbClient.searchMulti(query)
                            else -> emptyList()
                        }
                    }
                } else {
                    tmdbClient.searchMulti(query)
                }
                if (scrollHomeShelves.visibility == View.VISIBLE) return@launch
                if (catalogMatches.isNotEmpty()) {
                    tmdbSearchAdapter.submitList(catalogMatches)
                    layoutTmdbSearchResults.visibility = View.VISIBLE
                    updateDpadFocusRoutes()
                }
            }
        }

        val detectedTrailingYear = TRAILING_YEAR_REGEX.find(query)?.groupValues?.getOrNull(1).orEmpty()
        activePreferredYear = preferredYear.trim()
            .ifBlank { detectedTrailingYear }
            .takeIf { it.length == 4 && it.all { ch -> ch.isDigit() } }
            .orEmpty()

        searchJob = uiScope.launch {
            allResults = emptyList()
            currentFilter = QualityFilter.ALL
            updateFilterChipsUi()
            adapter.submitList(emptyList())
            rvRecentSearches.visibility = View.GONE
            layoutFilters.visibility = View.GONE
            scrollHomeShelves.visibility = View.GONE
            rvResults.visibility = View.GONE
            layoutEmpty.visibility = View.VISIBLE
            progressSearch.visibility = View.VISIBLE
            tvEmptyMessage.text = getString(R.string.searching)
            updateDpadFocusRoutes()

            var response = searchEngine.search(query, preferredYear = activePreferredYear)
            var matchedQuery = query

            if (response.items.isEmpty()) {
                val retryList = LinkedHashSet<String>()
                val withoutYear = TRAILING_YEAR_REGEX.replace(query, "").trim()
                if (withoutYear.length >= 2 && !withoutYear.equals(query, ignoreCase = true)) {
                    retryList.add(withoutYear)
                }
                for (fq in fallbackQueries) {
                    val clean = fq.trim()
                    if (clean.isNotBlank() && !clean.equals(query, ignoreCase = true)) {
                        retryList.add(clean)
                    }
                }

                for (altQuery in retryList) {
                    tvEmptyMessage.text = "Уточняем поиск: $altQuery…"
                    val altResp = searchEngine.search(altQuery, preferredYear = activePreferredYear)
                    if (altResp.items.isNotEmpty()) {
                        response = altResp
                        matchedQuery = altQuery
                        break
                    }
                }
            }

            progressSearch.visibility = View.GONE

            if (response.items.isNotEmpty()) {
                if (!matchedQuery.equals(query, ignoreCase = true)) {
                    etSearch.setText(matchedQuery)
                    etSearch.setSelection(matchedQuery.length)
                    Toast.makeText(
                        this@MainActivity,
                        "Показаны раздачи по запросу «$matchedQuery»",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                allResults = response.items
                lastSourceName = response.sourceName
                scrollHomeShelves.visibility = View.GONE
                layoutFilters.visibility = View.VISIBLE
                renderFilteredResults(focusFirst = true)
            } else {
                layoutFilters.visibility = View.GONE
                scrollHomeShelves.visibility = View.GONE
                rvResults.visibility = View.GONE
                layoutEmpty.visibility = View.VISIBLE
                val rawErr = response.error.orEmpty()
                if (rawErr.isNotBlank()) {
                    AppLogger.w("Search", "Запрос '$query': $rawErr")
                }
                val isBlockedRutorFallback = storage.usePublicJacRed &&
                    (rawErr.contains("rutor", ignoreCase = true) ||
                        rawErr.contains("Unable to resolve host", ignoreCase = true))
                tvEmptyMessage.text = when {
                    rawErr.isBlank() || isBlockedRutorFallback ->
                        "Раздачи по запросу «$query» не найдены"
                    else -> rawErr
                }
                updateDpadFocusRoutes()
            }
        }
    }

    private fun openTorrent(item: TorrentItem, forcedFileId: Int? = null, forcedEpisodeLabel: String = "", fromHistory: Boolean = false) {
        val link = item.playableLink
        if (link.isBlank()) {
            Toast.makeText(this, "У раздачи нет magnet-ссылки", Toast.LENGTH_SHORT).show()
            return
        }

        launchJob?.cancel()
        launchJob = uiScope.launch {
            showLoadingOverlay(item.title, "Проверка TorrServe…", showBuffer = false)

            val version = torrServeStarter.ensureRunningSmart(this@MainActivity, allowUiFallback = true)
            if (version == null) {
                hideLoadingOverlay()
                setStatusIndicator(R.color.status_err, getString(R.string.status_offline))
                Toast.makeText(
                    this@MainActivity,
                    "TorrServe недоступен. Запустите TorrServe MatriX или проверьте адрес в настройках.",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            setStatusIndicator(R.color.status_ok, "TorrServe: ${version.take(14)}")

            if (lastPlayedHash.isNotBlank()) {
                torrServeClient.stopAndRemoveTorrent(lastPlayedHash)
                lastPlayedHash = ""
            }

            tvLoadingStep.text = "Добавление раздачи в TorrServe…"
            val added = runCatching { torrServeClient.addTorrent(link, item.title) }
                .onFailure {
                    AppLogger.e("TorrServe", "Ошибка добавления раздачи (${item.title})", it)
                    hideLoadingOverlay()
                    Toast.makeText(
                        this@MainActivity,
                        "Ошибка TorrServe: ${it.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
                .getOrNull() ?: return@launch

            val hash = added.hash.ifBlank { link }
            if (added.hash.isNotBlank()) {
                lastPlayedHash = added.hash
            }

            tvLoadingStep.text = "Получение списка видеофайлов…"
            val files = if (added.files.isNotEmpty()) {
                val vids = torrServeClient.filterAndSortVideos(added.files)
                if (vids.isNotEmpty()) vids else added.files
            } else {
                torrServeClient.waitForVideoFiles(hash, timeoutMs = 14_000L)
            }

            if (forcedFileId != null) {
                val matched = files.firstOrNull { it.id == forcedFileId }
                    ?: TorrServeFile(id = forcedFileId, path = forcedEpisodeLabel.ifBlank { "${item.title}.mkv" }, length = 0L)
                bufferAndLaunchFile(
                    hash = hash,
                    link = link,
                    displayTitle = item.title,
                    episodeLabel = forcedEpisodeLabel.ifBlank { matched.fileName },
                    file = matched,
                    fromHistory = fromHistory
                )
            } else if (files.size > 1) {
                hideLoadingOverlay()
                showEpisodePickerDialog(item.title, hash, link, files)
            } else {
                val file = files.firstOrNull()
                    ?: TorrServeFile(id = 1, path = "${item.title}.mkv", length = 0L)
                bufferAndLaunchFile(
                    hash = hash,
                    link = link,
                    displayTitle = item.title,
                    episodeLabel = "",
                    file = file,
                    fromHistory = fromHistory
                )
            }
        }
    }

    private fun openHistoryEntry(item: TorrentItem, entry: WatchHistoryEntry) {
        openTorrent(
            item = item,
            forcedFileId = entry.fileId,
            forcedEpisodeLabel = entry.episodeLabel,
            fromHistory = true
        )
    }

    private fun showEpisodePickerDialog(
        torrentTitle: String,
        hash: String,
        link: String,
        files: List<TorrServeFile>
    ) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_episodes)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.78).toInt(),
            (resources.displayMetrics.heightPixels * 0.80).toInt()
        )

        val tvHeader = dialog.findViewById<TextView>(R.id.tvEpisodesHeader)
        val tvCount = dialog.findViewById<TextView>(R.id.tvEpisodesCount)
        val rvEpisodes = dialog.findViewById<RecyclerView>(R.id.rvEpisodes)

        tvHeader.text = torrentTitle
        fun refreshEpisodeHeader() {
            val watchedCount = files.count { storage.isEpisodeCompleted(hash, it.id) }
            tvCount.text = "Серий: ${files.size} (просмотрено: $watchedCount) • OK — смотреть • Удерж. OK — отметка"
        }
        refreshEpisodeHeader()

        lateinit var episodeAdapter: SmartEpisodeAdapter
        episodeAdapter = SmartEpisodeAdapter(
            files = files,
            currentPlayingFileId = null,
            lastOpenedFileId = storage.getLastEpisodeForTorrent(hash),
            progressProvider = { fileId -> storage.getEpisodeProgress(hash, fileId) },
            completedChecker = { fileId -> storage.isEpisodeCompleted(hash, fileId) },
            onEpisodeClick = { selectedFile ->
                dialog.dismiss()
                launchJob?.cancel()
                launchJob = uiScope.launch {
                    bufferAndLaunchFile(
                        hash = hash,
                        link = link,
                        displayTitle = torrentTitle,
                        episodeLabel = selectedFile.fileName,
                        file = selectedFile
                    )
                }
            },
            onEpisodeToggleWatched = { selectedFile ->
                val nowWatched = storage.toggleEpisodeWatched(hash, selectedFile.id)
                episodeAdapter.notifyDataSetChanged()
                refreshEpisodeHeader()
                Toast.makeText(
                    this,
                    if (nowWatched) "✓ Отмечено как просмотренное" else "Отметка просмотра снята",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        val lm = LinearLayoutManager(this)
        rvEpisodes.layoutManager = lm
        rvEpisodes.adapter = episodeAdapter

        dialog.setOnCancelListener {
            if (lastPlayedHash.isNotBlank()) {
                val h = lastPlayedHash
                lastPlayedHash = ""
                uiScope.launch { torrServeClient.stopAndRemoveTorrent(h) }
            }
        }

        dialog.show()
        SystemUiHelper.applyImmersiveToDialog(dialog)

        val targetIdx = storage.resolveResumeEpisodeIndex(hash, files).coerceIn(0, files.lastIndex)
        val topOffset = (72 * resources.displayMetrics.density).toInt()
        lm.scrollToPositionWithOffset(targetIdx, topOffset)
        rvEpisodes.post {
            val vh = rvEpisodes.findViewHolderForAdapterPosition(targetIdx)
            if (vh != null) {
                vh.itemView.requestFocus()
            } else {
                lm.scrollToPositionWithOffset(targetIdx, topOffset)
                rvEpisodes.post {
                    rvEpisodes.findViewHolderForAdapterPosition(targetIdx)?.itemView?.requestFocus()
                        ?: rvEpisodes.getChildAt(0)?.requestFocus()
                }
            }
        }
    }

    private suspend fun bufferAndLaunchFile(
        hash: String,
        link: String,
        displayTitle: String,
        episodeLabel: String,
        file: TorrServeFile,
        fromHistory: Boolean = false
    ) {
        val fullTitle = if (episodeLabel.isNotBlank()) "$displayTitle — $episodeLabel" else displayTitle
        showLoadingOverlay(fullTitle, "Буферизация потока…", showBuffer = true)
        progressBuffer.progress = 0
        tvLoadingStats.text = "Поиск пиров…"

        withContext(Dispatchers.IO) {
            runCatching { torrServeClient.triggerPreload(hash, file.id) }
        }
        torrServeClient.preloadWithProgress(hash, file.id) { info ->
            val pct = info.preloadPercent()
            progressBuffer.progress = pct
            tvLoadingStep.text = if (info.statString.isNotBlank()) info.statString else "Буферизация…"
            tvLoadingStats.text = "Буфер: $pct%  •  ${info.formattedSpeed()}  •  Пиры: ${info.activePeers}/${info.totalPeers} (сиды: ${info.connectedSeeders})"
        }

        val streamUrl = torrServeClient.buildStreamUrl(hash, file.id, file.fileName)
        val savedPos = storage.getSavedPositionMs(link, file.id, hash)

        val selectedEngine = storage.playerEngine
        val launchResult = if (selectedEngine != StorageManager.PLAYER_ENGINE_EXTERNAL) {
            tvLoadingStep.text = if (selectedEngine == StorageManager.PLAYER_ENGINE_VLC) {
                "Запуск встроенного VLC…"
            } else {
                "Запуск встроенного плеера…"
            }
            playerController.playBuiltIn(
                streamUrl = streamUrl,
                title = displayTitle,
                episodeLabel = episodeLabel,
                link = link,
                fileId = file.id,
                startPositionMs = savedPos,
                engine = selectedEngine,
                fromHistory = fromHistory
            )
        } else {
            tvLoadingStep.text = "Запуск внешнего плеера…"
            playerController.playExternal(streamUrl, fullTitle)
        }

        hideLoadingOverlay()

        if (launchResult.launched) {
            storage.setLastEpisodeForTorrent(hash, file.id)
            if (selectedEngine == StorageManager.PLAYER_ENGINE_EXTERNAL) {
                storage.markEpisodeWatched(hash, file.id)
                storage.saveWatchPosition(
                    title = displayTitle,
                    link = link,
                    fileId = file.id,
                    episodeLabel = episodeLabel,
                    positionMs = 0L,
                    durationMs = 0L
                )
            }
            waitingForPlayerReturn = true
        } else {
            Toast.makeText(
                this@MainActivity,
                launchResult.error ?: "Не удалось открыть плеер",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showLoadingOverlay(title: String, step: String, showBuffer: Boolean) {
        tvLoadingTitle.text = title
        tvLoadingStep.text = step
        progressBuffer.visibility = if (showBuffer) View.VISIBLE else View.GONE
        tvLoadingStats.visibility = if (showBuffer) View.VISIBLE else View.GONE
        layoutLoadingOverlay.visibility = View.VISIBLE
        layoutLoadingOverlay.requestFocus()
    }

    private fun hideLoadingOverlay() {
        layoutLoadingOverlay.visibility = View.GONE
    }

    private fun runWithStoragePermission(action: () -> Unit) {
        if (maintenanceManager.needsLegacyStoragePermission()) {
            pendingStorageAction = action
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            action()
        }
    }

    private fun showTorrServeManagerDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_torrserve_manager)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.80).toInt(),
            (resources.displayMetrics.heightPixels * 0.82).toInt()
        )

        val tvSubtitle = dialog.findViewById<TextView>(R.id.tvTsManagerSubtitle)
        val btnRefresh = dialog.findViewById<TextView>(R.id.btnTsRefresh)
        val btnClearAll = dialog.findViewById<TextView>(R.id.btnTsClearAll)
        val btnClose = dialog.findViewById<TextView>(R.id.btnTsClose)
        val rvTorrents = dialog.findViewById<RecyclerView>(R.id.rvTsTorrents)
        val layoutEmpty = dialog.findViewById<LinearLayout>(R.id.layoutTsEmpty)
        val progressLoading = dialog.findViewById<ProgressBar>(R.id.progressTsLoading)
        val tvEmpty = dialog.findViewById<TextView>(R.id.tvTsEmpty)

        lateinit var tsAdapter: TorrServeAdapter

        fun loadList() {
            torrServeManagerJob?.cancel()
            rvTorrents.visibility = View.GONE
            layoutEmpty.visibility = View.VISIBLE
            progressLoading.visibility = View.VISIBLE
            tvEmpty.text = getString(R.string.ts_manager_loading)
            tvSubtitle.text = getString(R.string.ts_manager_loading)

            torrServeManagerJob = uiScope.launch {
                val res = runCatching { torrServeClient.listTorrents() }
                if (!dialog.isShowing) return@launch
                progressLoading.visibility = View.GONE

                res.onSuccess { list ->
                    if (list.isNotEmpty()) {
                        tsAdapter.submitList(list)
                        tvSubtitle.text = "Активных раздач в памяти: ${list.size}"
                        layoutEmpty.visibility = View.GONE
                        rvTorrents.visibility = View.VISIBLE
                        btnRefresh.nextFocusDownId = R.id.rvTsTorrents
                        btnClearAll.nextFocusDownId = R.id.rvTsTorrents
                        btnClose.nextFocusDownId = R.id.rvTsTorrents
                        rvTorrents.post {
                            rvTorrents.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                                ?: rvTorrents.getChildAt(0)?.requestFocus()
                        }
                    } else {
                        tsAdapter.submitList(emptyList())
                        tvSubtitle.text = "Активных раздач: 0"
                        rvTorrents.visibility = View.GONE
                        layoutEmpty.visibility = View.VISIBLE
                        tvEmpty.text = getString(R.string.ts_manager_empty)
                        btnRefresh.nextFocusDownId = R.id.btnTsRefresh
                        btnClearAll.nextFocusDownId = R.id.btnTsClearAll
                        btnClose.nextFocusDownId = R.id.btnTsClose
                        btnClose.requestFocus()
                    }
                }.onFailure { err ->
                    AppLogger.e("TorrServe", "Ошибка получения списка раздач", err)
                    tvSubtitle.text = "Нет связи (${storage.torrServeUrl})"
                    rvTorrents.visibility = View.GONE
                    layoutEmpty.visibility = View.VISIBLE
                    tvEmpty.text = getString(R.string.ts_manager_offline)
                    btnRefresh.nextFocusDownId = R.id.btnTsRefresh
                    btnClearAll.nextFocusDownId = R.id.btnTsClearAll
                    btnClose.nextFocusDownId = R.id.btnTsClose
                    btnRefresh.requestFocus()
                }
            }
        }

        tsAdapter = TorrServeAdapter { item ->
            torrServeManagerJob?.cancel()
            torrServeManagerJob = uiScope.launch {
                torrServeClient.stopAndRemoveTorrent(item.hash)
                if (lastPlayedHash == item.hash) {
                    lastPlayedHash = ""
                }
                AppLogger.i("TorrServe", "Удалена раздача: ${item.title.ifBlank { item.hash }}")
                Toast.makeText(this@MainActivity, "Раздача остановлена и удалена", Toast.LENGTH_SHORT).show()
                if (dialog.isShowing) loadList()
            }
        }

        rvTorrents.layoutManager = LinearLayoutManager(this)
        rvTorrents.adapter = tsAdapter

        btnRefresh.setOnClickListener { loadList() }
        btnClearAll.setOnClickListener {
            torrServeManagerJob?.cancel()
            torrServeManagerJob = uiScope.launch {
                progressLoading.visibility = View.VISIBLE
                tvSubtitle.text = "Очистка TorrServe…"
                val count = runCatching { torrServeClient.clearAllTorrents() }
                    .onFailure { AppLogger.e("TorrServe", "Ошибка очистки всех раздач", it) }
                    .getOrDefault(0)
                lastPlayedHash = ""
                AppLogger.i("TorrServe", "Очистка всех раздач: удалено $count")
                Toast.makeText(
                    this@MainActivity,
                    if (count > 0) "Остановлено и удалено раздач: $count" else "Нечего очищать",
                    Toast.LENGTH_SHORT
                ).show()
                if (dialog.isShowing) loadList()
            }
        }
        btnClose.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            torrServeManagerJob?.cancel()
        }

        dialog.show()
        SystemUiHelper.applyImmersiveToDialog(dialog)
        btnRefresh.requestFocus()
        loadList()
    }

    private fun showSettingsDialog(focusCatalogKey: Boolean = false) {
        hideKeyboard()
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_settings)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.86).toInt(),
            (resources.displayMetrics.heightPixels * 0.88).toInt()
        )

        // Header & containers
        val btnSettingsBack = dialog.findViewById<TextView>(R.id.btnSettingsBack)
        val viewBrandDot = dialog.findViewById<View>(R.id.viewSettingsBrandDot)
        val tvSettingsHeader = dialog.findViewById<TextView>(R.id.tvSettingsHeader)
        val tvVersion = dialog.findViewById<TextView>(R.id.tvSettingsVersion)
        val layoutHub = dialog.findViewById<LinearLayout>(R.id.layoutSettingsHub)
        val scrollSettings = dialog.findViewById<ScrollView>(R.id.scrollSettings)

        // Hub tiles (2x3)
        val tilePlayer = dialog.findViewById<LinearLayout>(R.id.tilePlayer)
        val tileNetwork = dialog.findViewById<LinearLayout>(R.id.tileNetwork)
        val tileCatalog = dialog.findViewById<LinearLayout>(R.id.tileCatalog)
        val tileSearch = dialog.findViewById<LinearLayout>(R.id.tileSearch)
        val tileTorrServe = dialog.findViewById<LinearLayout>(R.id.tileTorrServe)
        val tileSystem = dialog.findViewById<LinearLayout>(R.id.tileSystem)

        val tvTilePlayerStatus = dialog.findViewById<TextView>(R.id.tvTilePlayerStatus)
        val tvTileNetworkStatus = dialog.findViewById<TextView>(R.id.tvTileNetworkStatus)
        val tvTileCatalogStatus = dialog.findViewById<TextView>(R.id.tvTileCatalogStatus)
        val tvTileSearchStatus = dialog.findViewById<TextView>(R.id.tvTileSearchStatus)
        val tvTileTorrServeStatus = dialog.findViewById<TextView>(R.id.tvTileTorrServeStatus)
        val tvTileSystemStatus = dialog.findViewById<TextView>(R.id.tvTileSystemStatus)

        // Section containers
        val sectionPlayer = dialog.findViewById<LinearLayout>(R.id.sectionPlayer)
        val sectionNetwork = dialog.findViewById<LinearLayout>(R.id.sectionNetwork)
        val sectionCatalog = dialog.findViewById<LinearLayout>(R.id.sectionCatalog)
        val sectionSearch = dialog.findViewById<LinearLayout>(R.id.sectionSearch)
        val sectionTorrServe = dialog.findViewById<LinearLayout>(R.id.sectionTorrServe)
        val sectionSystem = dialog.findViewById<LinearLayout>(R.id.sectionSystem)

        // Section 1: Player controls
        val btnPlayerBuiltin = dialog.findViewById<TextView>(R.id.btnPlayerBuiltin)
        val btnPlayerVlc = dialog.findViewById<TextView>(R.id.btnPlayerVlc)
        val btnPlayerExternal = dialog.findViewById<TextView>(R.id.btnPlayerExternal)
        val btnBufferFast = dialog.findViewById<TextView>(R.id.btnBufferFast)
        val btnBufferStandard = dialog.findViewById<TextView>(R.id.btnBufferStandard)
        val btnBuffer4k = dialog.findViewById<TextView>(R.id.btnBuffer4k)
        val btnToggleCornerStats = dialog.findViewById<TextView>(R.id.btnToggleCornerStats)
        val btnTogglePixelShift = dialog.findViewById<TextView>(R.id.btnTogglePixelShift)
        val btnCornerTopRight = dialog.findViewById<TextView>(R.id.btnCornerTopRight)
        val btnCornerTopLeft = dialog.findViewById<TextView>(R.id.btnCornerTopLeft)
        val btnCornerBottomRight = dialog.findViewById<TextView>(R.id.btnCornerBottomRight)
        val btnToggleAfr = dialog.findViewById<TextView>(R.id.btnToggleAfr)

        // Section 2: Network controls
        val btnToggleDoh = dialog.findViewById<TextView>(R.id.btnToggleDoh)
        val btnToggleDpiBypass = dialog.findViewById<TextView>(R.id.btnToggleDpiBypass)
        val etNetworkProxy = dialog.findViewById<EditText>(R.id.etNetworkProxy)
        val btnCheckMirrors = dialog.findViewById<TextView>(R.id.btnCheckMirrors)
        val layoutMirrorResults = dialog.findViewById<LinearLayout>(R.id.layoutMirrorResults)
        val progressMirrorCheck = dialog.findViewById<ProgressBar>(R.id.progressMirrorCheck)
        val tvMirrorCheckStatus = dialog.findViewById<TextView>(R.id.tvMirrorCheckStatus)
        val layoutMirrorList = dialog.findViewById<LinearLayout>(R.id.layoutMirrorList)

        // Section 3: Catalog controls
        val btnToggleTmdbShowcase = dialog.findViewById<TextView>(R.id.btnToggleTmdbShowcase)
        val btnCatalogTorrents = dialog.findViewById<TextView>(R.id.btnCatalogTorrents)
        val btnCatalogKinopoisk = dialog.findViewById<TextView>(R.id.btnCatalogKinopoisk)
        val btnCatalogTmdb = dialog.findViewById<TextView>(R.id.btnCatalogTmdb)
        val etKinopoiskApiKey = dialog.findViewById<EditText>(R.id.etKinopoiskApiKey)
        val etKinopoiskDevApiKey = dialog.findViewById<EditText>(R.id.etKinopoiskDevApiKey)
        val etTmdbApiKey = dialog.findViewById<EditText>(R.id.etTmdbApiKey)
        val etTmdbApiUrl = dialog.findViewById<EditText>(R.id.etTmdbApiUrl)
        val etTmdbImageUrl = dialog.findViewById<EditText>(R.id.etTmdbImageUrl)

        // Section 4: Search controls
        val btnTogglePublicJacRed = dialog.findViewById<TextView>(R.id.btnTogglePublicJacRed)
        val btnToggleRutorFallback = dialog.findViewById<TextView>(R.id.btnToggleRutorFallback)
        val btnToggleHide4k = dialog.findViewById<TextView>(R.id.btnToggleHide4k)
        val etCustomParser = dialog.findViewById<EditText>(R.id.etCustomParserUrl)
        val etApiKey = dialog.findViewById<EditText>(R.id.etApiKey)
        val etRutorMirror = dialog.findViewById<EditText>(R.id.etRutorMirror)

        // Section 5: TorrServe controls
        val etTorrServe = dialog.findViewById<EditText>(R.id.etTorrServeUrl)
        val btnTorrServeManager = dialog.findViewById<TextView>(R.id.btnTorrServeManager)

        // Section 6: System controls
        val btnToggleAutoUpdate = dialog.findViewById<TextView>(R.id.btnToggleAutoUpdate)
        val btnCheckUpdates = dialog.findViewById<TextView>(R.id.btnCheckUpdates)
        val btnShowChangelog = dialog.findViewById<TextView>(R.id.btnShowChangelog)
        val btnWifiSync = dialog.findViewById<TextView>(R.id.btnWifiSync)
        val btnBackupExport = dialog.findViewById<TextView>(R.id.btnBackupExport)
        val btnBackupImport = dialog.findViewById<TextView>(R.id.btnBackupImport)
        val btnExportLogs = dialog.findViewById<TextView>(R.id.btnExportLogs)

        // Footer controls
        val btnCancel = dialog.findViewById<TextView>(R.id.btnCancelSettings)
        val btnSave = dialog.findViewById<TextView>(R.id.btnSaveSettings)

        tvVersion.text = "v${BuildConfig.VERSION_NAME}"

        var selectedPlayerEngine = storage.playerEngine
        var selectedBufferProfile = storage.bufferProfile
        var showCornerStats = storage.showPlayerStatsHud
        var plasmaShiftEnabled = storage.plasmaPixelShift
        var selectedStatsCorner = storage.playerStatsCorner
        var afrEnabled = storage.autoFrameRate
        var publicJacRedEnabled = storage.usePublicJacRed
        var rutorFallbackEnabled = storage.useRutorFallback
        var hide4kEnabled = storage.hide4kReleases
        var autoCheckUpdatesEnabled = storage.autoCheckUpdates
        var tmdbShowcaseEnabled = storage.showTmdbShowcase
        var selectedCatalogProvider = storage.catalogProvider
        var dohEnabled = storage.useDohDns
        var dpiBypassEnabled = storage.useDpiBypass

        var activeSectionId: Int = 0 // 0 = Hub, 1..6 = Sections
        var lastOpenedTile: View = tilePlayer

        fun refreshHubSubtitles() {
            val engShort = when (selectedPlayerEngine) {
                StorageManager.PLAYER_ENGINE_VLC -> "VLC"
                StorageManager.PLAYER_ENGINE_EXTERNAL -> "Внешний"
                else -> "Media3"
            }
            val bufShort = when (selectedBufferProfile) {
                StorageManager.BUFFER_PROFILE_FAST -> "Быстрый"
                StorageManager.BUFFER_PROFILE_4K -> "4K"
                else -> "Стандарт"
            }
            val hudShort = if (showCornerStats) "Плашка ВКЛ" else "Плашка ВЫКЛ"
            val afrShort = if (afrEnabled) " • AFR" else ""
            tvTilePlayerStatus.text = "$engShort • $bufShort • $hudShort$afrShort"

            val dohShort = if (dohEnabled) "DoH ВКЛ" else "DoH ВЫКЛ"
            val dpiShort = if (dpiBypassEnabled) " • DPI" else ""
            val proxyShort = if (etNetworkProxy.text.toString().trim().isNotBlank()) "Прокси задан" else "Прокси нет"
            tvTileNetworkStatus.text = "$dohShort$dpiShort • $proxyShort"

            val catName = when (selectedCatalogProvider) {
                StorageManager.CATALOG_PROVIDER_TORRENTS -> "Торренты"
                StorageManager.CATALOG_PROVIDER_TMDB -> "TMDB"
                else -> "Кинопоиск"
            }
            val showShort = if (tmdbShowcaseEnabled) "Витрина ВКЛ" else "Витрина ВЫКЛ"
            tvTileCatalogStatus.text = "$catName • $showShort"

            val srcParts = mutableListOf<String>()
            if (publicJacRedEnabled) srcParts.add("JacRed")
            if (rutorFallbackEnabled) srcParts.add("Rutor")
            if (etCustomParser.text.toString().trim().isNotBlank()) srcParts.add("Свой")
            val no4kShort = if (hide4kEnabled) " • Без 4K" else ""
            val srcBase = if (srcParts.isEmpty()) "Отключено" else srcParts.joinToString(" • ")
            tvTileSearchStatus.text = "$srcBase$no4kShort"

            val tsClean = etTorrServe.text.toString().trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .ifBlank { "127.0.0.1:8090" }
            tvTileTorrServeStatus.text = "$tsClean • Менеджер"

            tvTileSystemStatus.text = "v${BuildConfig.VERSION_NAME} • Wi-Fi • Бэкап"
        }

        fun refreshPlayerChips() {
            btnPlayerBuiltin.isSelected = selectedPlayerEngine == StorageManager.PLAYER_ENGINE_MEDIA3
            btnPlayerVlc.isSelected = selectedPlayerEngine == StorageManager.PLAYER_ENGINE_VLC
            btnPlayerExternal.isSelected = selectedPlayerEngine == StorageManager.PLAYER_ENGINE_EXTERNAL
            btnToggleCornerStats.isSelected = showCornerStats
            btnToggleCornerStats.text = getString(
                if (showCornerStats) R.string.player_corner_stats_on else R.string.player_corner_stats_off
            )
            btnTogglePixelShift.isSelected = plasmaShiftEnabled
            btnTogglePixelShift.text = getString(
                if (plasmaShiftEnabled) R.string.player_pixel_shift_on else R.string.player_pixel_shift_off
            )
            btnCornerTopRight.isSelected = selectedStatsCorner == StorageManager.STATS_CORNER_TOP_RIGHT
            btnCornerTopLeft.isSelected = selectedStatsCorner == StorageManager.STATS_CORNER_TOP_LEFT
            btnCornerBottomRight.isSelected = selectedStatsCorner == StorageManager.STATS_CORNER_BOTTOM_RIGHT
            btnToggleAfr.isSelected = afrEnabled
            btnToggleAfr.text = getString(if (afrEnabled) R.string.player_afr_on else R.string.player_afr_off)
            refreshHubSubtitles()
        }

        fun refreshBufferChips() {
            btnBufferFast.isSelected = selectedBufferProfile == StorageManager.BUFFER_PROFILE_FAST
            btnBufferStandard.isSelected = selectedBufferProfile == StorageManager.BUFFER_PROFILE_STANDARD
            btnBuffer4k.isSelected = selectedBufferProfile == StorageManager.BUFFER_PROFILE_4K
            refreshHubSubtitles()
        }

        fun refreshSourceChips() {
            btnTogglePublicJacRed.isSelected = publicJacRedEnabled
            btnTogglePublicJacRed.text = getString(
                if (publicJacRedEnabled) R.string.source_jacred_on else R.string.source_jacred_off
            )
            btnToggleRutorFallback.isSelected = rutorFallbackEnabled
            btnToggleRutorFallback.text = getString(
                if (rutorFallbackEnabled) R.string.source_rutor_on else R.string.source_rutor_off
            )
            btnToggleHide4k.isSelected = hide4kEnabled
            btnToggleHide4k.text = getString(
                if (hide4kEnabled) R.string.search_hide_4k_on else R.string.search_hide_4k_off
            )
            btnToggleAutoUpdate.isSelected = autoCheckUpdatesEnabled
            btnToggleAutoUpdate.text = getString(
                if (autoCheckUpdatesEnabled) R.string.auto_update_on else R.string.auto_update_off
            )
            btnToggleTmdbShowcase.isSelected = tmdbShowcaseEnabled
            btnToggleTmdbShowcase.text = getString(
                if (tmdbShowcaseEnabled) R.string.tmdb_showcase_on else R.string.tmdb_showcase_off
            )
            btnCatalogTorrents.isSelected = selectedCatalogProvider == StorageManager.CATALOG_PROVIDER_TORRENTS
            btnCatalogKinopoisk.isSelected = selectedCatalogProvider == StorageManager.CATALOG_PROVIDER_KINOPOISK
            btnCatalogTmdb.isSelected = selectedCatalogProvider == StorageManager.CATALOG_PROVIDER_TMDB
            btnToggleDoh.isSelected = dohEnabled
            btnToggleDoh.text = getString(if (dohEnabled) R.string.net_doh_on else R.string.net_doh_off)
            btnToggleDpiBypass.isSelected = dpiBypassEnabled
            btnToggleDpiBypass.text = getString(if (dpiBypassEnabled) R.string.net_dpi_on else R.string.net_dpi_off)
            refreshHubSubtitles()
        }

        fun populateFieldsFromStorage() {
            selectedPlayerEngine = storage.playerEngine
            selectedBufferProfile = storage.bufferProfile
            showCornerStats = storage.showPlayerStatsHud
            plasmaShiftEnabled = storage.plasmaPixelShift
            selectedStatsCorner = storage.playerStatsCorner
            afrEnabled = storage.autoFrameRate
            publicJacRedEnabled = storage.usePublicJacRed
            rutorFallbackEnabled = storage.useRutorFallback
            hide4kEnabled = storage.hide4kReleases
            autoCheckUpdatesEnabled = storage.autoCheckUpdates
            etTorrServe.setText(storage.torrServeUrl)
            etCustomParser.setText(storage.customParserUrl)
            etApiKey.setText(storage.parserApiKey)
            tmdbShowcaseEnabled = storage.showTmdbShowcase
            selectedCatalogProvider = storage.catalogProvider
            etRutorMirror.setText(storage.rutorMirrorUrl)
            etKinopoiskApiKey.setText(storage.kinopoiskApiKey)
            etKinopoiskDevApiKey.setText(storage.kinopoiskDevApiKey)
            etTmdbApiKey.setText(storage.tmdbApiKey)
            etTmdbApiUrl.setText(storage.tmdbApiBaseUrl)
            etTmdbImageUrl.setText(storage.tmdbImageBaseUrl)
            dohEnabled = storage.useDohDns
            dpiBypassEnabled = storage.useDpiBypass
            etNetworkProxy.setText(storage.networkProxyUrl)
            refreshPlayerChips()
            refreshBufferChips()
            refreshSourceChips()
        }

        populateFieldsFromStorage()

        val settingsInputs = listOf(
            etTorrServe,
            etCustomParser,
            etApiKey,
            etRutorMirror,
            etKinopoiskApiKey,
            etKinopoiskDevApiKey,
            etTmdbApiKey,
            etTmdbApiUrl,
            etTmdbImageUrl,
            etNetworkProxy
        )

        fun hideDialogKeyboard() {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val token = dialog.currentFocus?.windowToken ?: dialog.window?.decorView?.windowToken
            if (token != null) {
                imm?.hideSoftInputFromWindow(token, 0)
            }
            for (input in settingsInputs) {
                if (input.hasFocus()) {
                    input.clearFocus()
                }
            }
        }

        val allSections = listOf(sectionPlayer, sectionNetwork, sectionCatalog, sectionSearch, sectionTorrServe, sectionSystem)

        fun showHub(focusTarget: View = lastOpenedTile) {
            hideDialogKeyboard()
            activeSectionId = 0
            refreshHubSubtitles()
            btnSettingsBack.visibility = View.GONE
            viewBrandDot.visibility = View.VISIBLE
            tvSettingsHeader.text = getString(R.string.settings_title)
            scrollSettings.visibility = View.GONE
            layoutHub.visibility = View.VISIBLE
            btnCancel.nextFocusUpId = R.id.tileSearch
            btnSave.nextFocusUpId = R.id.tileSystem
            focusTarget.post { focusTarget.requestFocus() }
        }

        fun openSection(sectionId: Int, customFocusTarget: View? = null) {
            hideDialogKeyboard()
            activeSectionId = sectionId
            layoutHub.visibility = View.GONE
            scrollSettings.visibility = View.VISIBLE
            scrollSettings.scrollTo(0, 0)
            for (sec in allSections) sec.visibility = View.GONE

            btnSettingsBack.visibility = View.VISIBLE
            viewBrandDot.visibility = View.GONE

            val defaultFocus: View
            val footerUpLeftId: Int
            val footerUpRightId: Int
            when (sectionId) {
                1 -> {
                    lastOpenedTile = tilePlayer
                    tvSettingsHeader.text = getString(R.string.settings_hub_player)
                    sectionPlayer.visibility = View.VISIBLE
                    defaultFocus = when (selectedPlayerEngine) {
                        StorageManager.PLAYER_ENGINE_VLC -> btnPlayerVlc
                        StorageManager.PLAYER_ENGINE_EXTERNAL -> btnPlayerExternal
                        else -> btnPlayerBuiltin
                    }
                    footerUpLeftId = R.id.btnToggleAfr
                    footerUpRightId = R.id.btnToggleAfr
                }
                2 -> {
                    lastOpenedTile = tileNetwork
                    tvSettingsHeader.text = getString(R.string.settings_hub_network)
                    sectionNetwork.visibility = View.VISIBLE
                    defaultFocus = btnToggleDoh
                    footerUpLeftId = R.id.btnCheckMirrors
                    footerUpRightId = R.id.btnCheckMirrors
                }
                3 -> {
                    lastOpenedTile = tileCatalog
                    tvSettingsHeader.text = getString(R.string.settings_hub_catalog)
                    sectionCatalog.visibility = View.VISIBLE
                    defaultFocus = btnToggleTmdbShowcase
                    footerUpLeftId = R.id.etTmdbImageUrl
                    footerUpRightId = R.id.etTmdbImageUrl
                }
                4 -> {
                    lastOpenedTile = tileSearch
                    tvSettingsHeader.text = getString(R.string.settings_hub_search)
                    sectionSearch.visibility = View.VISIBLE
                    defaultFocus = btnTogglePublicJacRed
                    footerUpLeftId = R.id.etRutorMirror
                    footerUpRightId = R.id.etRutorMirror
                }
                5 -> {
                    lastOpenedTile = tileTorrServe
                    tvSettingsHeader.text = getString(R.string.settings_hub_torrserve)
                    sectionTorrServe.visibility = View.VISIBLE
                    defaultFocus = btnTorrServeManager
                    footerUpLeftId = R.id.btnTorrServeManager
                    footerUpRightId = R.id.btnTorrServeManager
                }
                else -> {
                    lastOpenedTile = tileSystem
                    tvSettingsHeader.text = getString(R.string.settings_hub_system)
                    sectionSystem.visibility = View.VISIBLE
                    defaultFocus = btnToggleAutoUpdate
                    footerUpLeftId = R.id.btnBackupExport
                    footerUpRightId = R.id.btnExportLogs
                }
            }
            btnSettingsBack.nextFocusDownId = defaultFocus.id
            btnSettingsBack.nextFocusLeftId = R.id.btnSettingsBack
            btnSettingsBack.nextFocusRightId = R.id.btnSettingsBack
            btnSettingsBack.nextFocusUpId = R.id.btnSettingsBack
            btnCancel.nextFocusUpId = footerUpLeftId
            btnSave.nextFocusUpId = footerUpRightId

            val target = customFocusTarget ?: defaultFocus
            target.post { target.requestFocus() }
        }

        // Hub tile click listeners
        tilePlayer.setOnClickListener { openSection(1) }
        tileNetwork.setOnClickListener { openSection(2) }
        tileCatalog.setOnClickListener { openSection(3) }
        tileSearch.setOnClickListener { openSection(4) }
        tileTorrServe.setOnClickListener { openSection(5) }
        tileSystem.setOnClickListener { openSection(6) }
        btnSettingsBack.setOnClickListener { showHub(lastOpenedTile) }

        // Hardware BACK inside a section returns to the 2x3 Hub
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                if (activeSectionId != 0) {
                    showHub(lastOpenedTile)
                    true
                } else {
                    dialog.dismiss()
                    true
                }
            } else {
                false
            }
        }

        for (input in settingsInputs) {
            input.setOnEditorActionListener { _, actionId, event ->
                val isDone = actionId == EditorInfo.IME_ACTION_DONE ||
                    actionId == EditorInfo.IME_ACTION_NEXT ||
                    (event != null &&
                        event.action == KeyEvent.ACTION_DOWN &&
                        (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER))
                if (isDone) {
                    hideDialogKeyboard()
                    true
                } else {
                    false
                }
            }
        }

        scrollSettings.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_MOVE && settingsInputs.any { it.hasFocus() }) {
                hideDialogKeyboard()
            }
            false
        }

        btnPlayerBuiltin.setOnClickListener {
            hideDialogKeyboard()
            selectedPlayerEngine = StorageManager.PLAYER_ENGINE_MEDIA3
            refreshPlayerChips()
        }
        btnPlayerVlc.setOnClickListener {
            hideDialogKeyboard()
            selectedPlayerEngine = StorageManager.PLAYER_ENGINE_VLC
            refreshPlayerChips()
        }
        btnPlayerExternal.setOnClickListener {
            hideDialogKeyboard()
            selectedPlayerEngine = StorageManager.PLAYER_ENGINE_EXTERNAL
            refreshPlayerChips()
        }
        btnBufferFast.setOnClickListener {
            hideDialogKeyboard()
            selectedBufferProfile = StorageManager.BUFFER_PROFILE_FAST
            refreshBufferChips()
        }
        btnBufferStandard.setOnClickListener {
            hideDialogKeyboard()
            selectedBufferProfile = StorageManager.BUFFER_PROFILE_STANDARD
            refreshBufferChips()
        }
        btnBuffer4k.setOnClickListener {
            hideDialogKeyboard()
            selectedBufferProfile = StorageManager.BUFFER_PROFILE_4K
            refreshBufferChips()
        }
        btnToggleCornerStats.setOnClickListener {
            hideDialogKeyboard()
            showCornerStats = !showCornerStats
            refreshPlayerChips()
        }
        btnTogglePixelShift.setOnClickListener {
            hideDialogKeyboard()
            plasmaShiftEnabled = !plasmaShiftEnabled
            refreshPlayerChips()
        }
        btnCornerTopRight.setOnClickListener {
            hideDialogKeyboard()
            selectedStatsCorner = StorageManager.STATS_CORNER_TOP_RIGHT
            refreshPlayerChips()
        }
        btnCornerTopLeft.setOnClickListener {
            hideDialogKeyboard()
            selectedStatsCorner = StorageManager.STATS_CORNER_TOP_LEFT
            refreshPlayerChips()
        }
        btnCornerBottomRight.setOnClickListener {
            hideDialogKeyboard()
            selectedStatsCorner = StorageManager.STATS_CORNER_BOTTOM_RIGHT
            refreshPlayerChips()
        }
        btnToggleAfr.setOnClickListener {
            hideDialogKeyboard()
            afrEnabled = !afrEnabled
            refreshPlayerChips()
        }
        btnTogglePublicJacRed.setOnClickListener {
            hideDialogKeyboard()
            publicJacRedEnabled = !publicJacRedEnabled
            refreshSourceChips()
        }
        btnToggleRutorFallback.setOnClickListener {
            hideDialogKeyboard()
            rutorFallbackEnabled = !rutorFallbackEnabled
            refreshSourceChips()
        }
        btnToggleHide4k.setOnClickListener {
            hideDialogKeyboard()
            hide4kEnabled = !hide4kEnabled
            refreshSourceChips()
        }
        btnToggleAutoUpdate.setOnClickListener {
            hideDialogKeyboard()
            autoCheckUpdatesEnabled = !autoCheckUpdatesEnabled
            refreshSourceChips()
        }
        btnToggleTmdbShowcase.setOnClickListener {
            hideDialogKeyboard()
            tmdbShowcaseEnabled = !tmdbShowcaseEnabled
            refreshSourceChips()
        }
        btnCatalogTorrents.setOnClickListener {
            hideDialogKeyboard()
            selectedCatalogProvider = StorageManager.CATALOG_PROVIDER_TORRENTS
            refreshSourceChips()
        }
        btnCatalogKinopoisk.setOnClickListener {
            hideDialogKeyboard()
            selectedCatalogProvider = StorageManager.CATALOG_PROVIDER_KINOPOISK
            refreshSourceChips()
        }
        btnCatalogTmdb.setOnClickListener {
            hideDialogKeyboard()
            selectedCatalogProvider = StorageManager.CATALOG_PROVIDER_TMDB
            refreshSourceChips()
        }
        btnToggleDoh.setOnClickListener {
            hideDialogKeyboard()
            dohEnabled = !dohEnabled
            refreshSourceChips()
        }
        btnToggleDpiBypass.setOnClickListener {
            hideDialogKeyboard()
            dpiBypassEnabled = !dpiBypassEnabled
            refreshSourceChips()
        }

        btnTorrServeManager.setOnClickListener {
            hideDialogKeyboard()
            storage.torrServeUrl = etTorrServe.text.toString()
            showTorrServeManagerDialog()
        }

        fun persistDraftToStorage() {
            storage.playerEngine = selectedPlayerEngine
            storage.bufferProfile = selectedBufferProfile
            storage.showPlayerStatsHud = showCornerStats
            storage.plasmaPixelShift = plasmaShiftEnabled
            storage.playerStatsCorner = selectedStatsCorner
            storage.autoFrameRate = afrEnabled
            storage.usePublicJacRed = publicJacRedEnabled
            storage.useRutorFallback = rutorFallbackEnabled
            storage.hide4kReleases = hide4kEnabled
            storage.autoCheckUpdates = autoCheckUpdatesEnabled
            storage.torrServeUrl = etTorrServe.text.toString()
            storage.customParserUrl = etCustomParser.text.toString()
            storage.parserApiKey = etApiKey.text.toString()
            storage.rutorMirrorUrl = etRutorMirror.text.toString()
            storage.showTmdbShowcase = tmdbShowcaseEnabled
            storage.catalogProvider = selectedCatalogProvider
            storage.kinopoiskApiKey = etKinopoiskApiKey.text.toString()
            storage.kinopoiskDevApiKey = etKinopoiskDevApiKey.text.toString()
            storage.tmdbApiKey = etTmdbApiKey.text.toString()
            storage.tmdbApiBaseUrl = etTmdbApiUrl.text.toString()
            storage.tmdbImageBaseUrl = etTmdbImageUrl.text.toString()
            storage.useDohDns = dohEnabled
            storage.useDpiBypass = dpiBypassEnabled
            storage.networkProxyUrl = etNetworkProxy.text.toString().trim()
        }

        btnBackupExport.setOnClickListener {
            hideDialogKeyboard()
            persistDraftToStorage()
            runWithStoragePermission {
                val res = maintenanceManager.exportBackup(storage, playerPrefs)
                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
            }
        }

        btnBackupImport.setOnClickListener {
            hideDialogKeyboard()
            runWithStoragePermission {
                val res = maintenanceManager.importBackup(storage, playerPrefs)
                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                if (res.ok) {
                    NetworkHelper.clearClientCache()
                    PosterLoader.resetSessionMirrorState()
                    hideCamReleases = storage.hideCamReleases
                    onlyLiveSeeds = storage.onlyLiveSeeds
                    onlyDubReleases = storage.onlyDubReleases
                    hide4kReleases = storage.hide4kReleases
                    updateFilterChipsUi()
                    updateFavoriteButtonUi()
                    updateWatchlistButtonUi()
                    if (layoutFilters.visibility != View.VISIBLE && rvResults.visibility != View.VISIBLE) {
                        refreshHomeShelves()
                    }
                    if (dialog.isShowing) {
                        populateFieldsFromStorage()
                    }
                    loadTmdbShowcase(force = true)
                    refreshTorrServeStatus(autoStart = false)
                }
            }
        }

        btnExportLogs.setOnClickListener {
            hideDialogKeyboard()
            runWithStoragePermission {
                val res = maintenanceManager.exportLogs(storage)
                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
            }
        }

        btnShowChangelog.setOnClickListener {
            hideDialogKeyboard()
            updateManager.showChangelogDialog(this@MainActivity)
        }

        btnWifiSync.setOnClickListener {
            hideDialogKeyboard()
            wifiSyncDialogHelper.showWifiSyncDialog()
        }

        btnCheckUpdates.setOnClickListener {
            hideDialogKeyboard()
            Toast.makeText(this, "Проверяем релизы на GitHub…", Toast.LENGTH_SHORT).show()
            uiScope.launch {
                val result = updateManager.checkLatestReleaseDetailed()
                val release = result.release
                if (release != null) {
                    lastSuccessfulUpdateCheckMs = System.currentTimeMillis()
                    updateManager.showUpdateDialog(
                        activityContext = this@MainActivity,
                        release = release,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        manualCheck = true
                    )
                } else {
                    val detail = result.error?.let { " ($it)" }.orEmpty()
                    Toast.makeText(
                        this@MainActivity,
                        "Не удалось проверить GitHub$detail",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        btnCheckMirrors.setOnClickListener {
            hideDialogKeyboard()
            mirrorCheckJob?.cancel()
            layoutMirrorResults.visibility = View.VISIBLE
            progressMirrorCheck.visibility = View.VISIBLE
            tvMirrorCheckStatus.text = getString(R.string.checking_mirrors)
            layoutMirrorList.removeAllViews()

            val customUrlInput = etCustomParser.text.toString()
            val apiKeyInput = etApiKey.text.toString()
            val rutorInput = etRutorMirror.text.toString()
            val kpKeyInput = etKinopoiskApiKey.text.toString()
            val kpDevKeyInput = etKinopoiskDevApiKey.text.toString()
            val tmdbKeyInput = etTmdbApiKey.text.toString()
            val tmdbApiInput = etTmdbApiUrl.text.toString()
            val netOverride = NetworkHelper.NetworkConfig(
                useDoh = dohEnabled,
                useDpiBypass = dpiBypassEnabled,
                proxyUrl = etNetworkProxy.text.toString().trim()
            )

            mirrorCheckJob = uiScope.launch {
                val results = searchEngine.checkMirrors(
                    customUrl = customUrlInput,
                    apiKey = apiKeyInput,
                    rutorUrl = rutorInput,
                    networkOverride = netOverride
                ).toMutableList()
                if (kpKeyInput.isNotBlank()) {
                    results.add(kinopoiskClient.probeConnection(kpKeyInput, networkOverride = netOverride))
                }
                if (kpDevKeyInput.isNotBlank()) {
                    results.add(kinopoiskDevClient.probeConnection(kpDevKeyInput, networkOverride = netOverride))
                }
                if (tmdbKeyInput.isNotBlank()) {
                    results.add(tmdbClient.probeConnection(tmdbKeyInput, tmdbApiInput, networkOverride = netOverride))
                    results.add(tmdbClient.probePosterConnection(etTmdbImageUrl.text.toString(), networkOverride = netOverride))
                }
                if (!dialog.isShowing) return@launch

                progressMirrorCheck.visibility = View.GONE
                val okCount = results.count { it.ok }
                tvMirrorCheckStatus.text = "Проверка зеркал: доступно $okCount из ${results.size}"

                layoutMirrorList.removeAllViews()
                val dp4 = (4 * resources.displayMetrics.density).toInt()
                for (item in results) {
                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp4, 0, dp4)
                    }
                    val tvName = TextView(this@MainActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        text = item.name
                        textSize = 12f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                    }
                    val tvState = TextView(this@MainActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        text = if (item.ok) {
                            val okLabel = item.detail.ifBlank { "OK" }
                            "✓ $okLabel (${item.latencyMs} мс)"
                        } else {
                            "✕ ${item.detail}"
                        }
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(
                            ContextCompat.getColor(
                                this@MainActivity,
                                if (item.ok) R.color.status_ok else R.color.status_err
                            )
                        )
                    }
                    row.addView(tvName)
                    row.addView(tvState)
                    layoutMirrorList.addView(row)
                }
            }
        }

        isSettingsDialogOpen = true
        dialog.setOnDismissListener {
            isSettingsDialogOpen = false
            mirrorCheckJob?.cancel()
            showPendingUpdateIfReady()
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val proxyTrimmed = etNetworkProxy.text.toString().trim()
            val networkChanged = storage.useDohDns != dohEnabled ||
                storage.useDpiBypass != dpiBypassEnabled ||
                storage.networkProxyUrl != proxyTrimmed
            val catalogChanged = storage.showTmdbShowcase != tmdbShowcaseEnabled ||
                storage.catalogProvider != selectedCatalogProvider ||
                storage.kinopoiskApiKey != etKinopoiskApiKey.text.toString().trim() ||
                storage.kinopoiskDevApiKey != etKinopoiskDevApiKey.text.toString().trim() ||
                storage.tmdbApiKey != etTmdbApiKey.text.toString().trim() ||
                storage.tmdbApiBaseUrl != etTmdbApiUrl.text.toString().trim().trimEnd('/').ifBlank { StorageManager.DEFAULT_TMDB_API_URL } ||
                storage.tmdbImageBaseUrl != etTmdbImageUrl.text.toString().trim().trimEnd('/').ifBlank { StorageManager.DEFAULT_TMDB_IMAGE_URL } ||
                networkChanged

            val hide4kChanged = hide4kReleases != hide4kEnabled
            persistDraftToStorage()
            hide4kReleases = storage.hide4kReleases
            if (hide4kChanged) {
                updateFilterChipsUi()
                if (layoutFilters.visibility == View.VISIBLE && allResults.isNotEmpty()) {
                    renderFilteredResults(focusFirst = false)
                }
            }
            if (networkChanged) {
                NetworkHelper.clearClientCache()
            }
            dialog.dismiss()
            if (catalogChanged) {
                PosterLoader.resetSessionMirrorState()
                tmdbShelves = null
                torrentShelves = null
                tmdbLoadedOnce = false
                loadTmdbShowcase(force = true)
            }
            refreshTorrServeStatus(autoStart = false)
            Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
        SystemUiHelper.applyImmersiveToDialog(dialog)
        if (focusCatalogKey) {
            val keyTarget = when (selectedCatalogProvider) {
                StorageManager.CATALOG_PROVIDER_TORRENTS -> btnCatalogTorrents
                StorageManager.CATALOG_PROVIDER_KINOPOISK -> etKinopoiskApiKey
                else -> etTmdbApiKey
            }
            openSection(3, customFocusTarget = keyTarget)
        } else {
            showHub(tilePlayer)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etSearch.windowToken, 0)
    }

    companion object {
        const val EXTRA_AUTO_SEARCH_QUERY = "extra_auto_search_query"
        private const val AUTO_UPDATE_COOLDOWN_MS = 15L * 60L * 1000L
        private val TRAILING_YEAR_REGEX = Regex("\\s+\\(?((?:19|20)\\d{2})\\)?$")
        private val DUB_MARKER_REGEX = Regex(
            "(?:^|[^\\p{L}\\p{N}])(dub|дб|дубляж|дублирован(?:ный|ная|ное|ая|ый)?|дублир\\.?|продубляж|дуб|пд)(?:$|[^\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE
        )
        private val NON_DUB_VOICE_REGEX = Regex(
            "(?:^|[^\\p{L}\\p{N}])(mvo|dvo|avo|многоголос\\p{L}*|двухголос\\p{L}*|одноголос\\p{L}*|авторск\\p{L}*|закадр\\p{L}*|lostfilm|кубик|kubik|hdrezka|newstudio|alexfilm|baibako|jaskier|rhs|red\\s+head\\s+sound|субтитр\\p{L}*|sub|subs|original\\s+eng)(?:$|[^\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE
        )
        private val RUSSIAN_ORIGIN_REGEX = Regex(
            "(?:^|[^\\p{L}\\p{N}])(original\\s+rus|orig\\s+rus|оригинал\\s*\\(?\\s*рус\\p{L}*\\s*\\)?|оригинал\\s+rus|россия|российск\\p{L}*|ссср|рф|беларусь)(?:$|[^\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE
        )
        private val CYRILLIC_CHAR_REGEX = Regex("[А-Яа-яЁё]")
        private val LATIN_WORD_REGEX = Regex("[A-Za-z]{3,}")
        private val TECH_LATIN_WORDS = setOf(
            "web", "webrip", "webdl", "bdrip", "bdremux", "remux", "hdtv", "hdtvrip",
            "dvd", "dvdrip", "blu", "ray", "bluray", "uhd", "hdr", "avc", "hevc",
            "xvid", "divx", "rus", "aac", "dts", "ddp", "rip", "satrip", "iptvrip",
            "tvrip", "series", "season", "episode", "hdrip", "fhd"
        )

        fun isDubbedTorrent(item: TorrentItem): Boolean {
            if (DUB_MARKER_REGEX.containsMatchIn(item.title)) return true
            if (item.voices.any { v ->
                    val lower = v.lowercase(Locale.ROOT)
                    lower.contains("дубляж") ||
                        lower.contains("дублир") ||
                        lower.contains("dub") ||
                        DUB_MARKER_REGEX.containsMatchIn(v)
                }
            ) {
                return true
            }
            return isRussianOriginalTorrent(item)
        }

        private fun isRussianOriginalTorrent(item: TorrentItem): Boolean {
            if (NON_DUB_VOICE_REGEX.containsMatchIn(item.title)) return false
            if (item.voices.any { v -> NON_DUB_VOICE_REGEX.containsMatchIn(v) }) return false

            if (RUSSIAN_ORIGIN_REGEX.containsMatchIn(item.title)) return true
            if (item.voices.any { v -> RUSSIAN_ORIGIN_REGEX.containsMatchIn(v) }) return true

            // Heuristic: purely Cyrillic movie/series title before '(' or '[' with no foreign slash title & no voiceover tags
            val headTitle = item.title
                .substringBefore('[')
                .substringBefore('(')
                .trim()
            if (headTitle.length < 3 || !CYRILLIC_CHAR_REGEX.containsMatchIn(headTitle)) {
                return false
            }
            val foreignWords = LATIN_WORD_REGEX.findAll(headTitle)
                .map { it.value.lowercase(Locale.US) }
                .filterNot { it in TECH_LATIN_WORDS }
                .toList()
            if (foreignWords.isNotEmpty()) return false

            return item.voices.isEmpty()
        }
    }
}