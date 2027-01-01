package com.sillyplayer.app

import com.sillyplayer.app.ui.RadioScreen
import com.sillyplayer.app.ui.SharedPlaylistDetailScreen
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.isOnline
import com.sillyplayer.app.sync.SyncRole
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sillyplayer.app.ui.AddMusicScreen
import com.sillyplayer.app.ui.AlbumDetailScreen
import com.sillyplayer.app.ui.AppViewModel
import com.sillyplayer.app.ui.CarLayoutMath
import com.sillyplayer.app.ui.LocalCarLayout
import com.sillyplayer.app.ui.ArtistDetailScreen
import com.sillyplayer.app.ui.DiagnosticsScreen
import com.sillyplayer.app.ui.DuetStatsScreen
import com.sillyplayer.app.ui.DownloadsScreen
import com.sillyplayer.app.ui.DiscoveryScreen
import com.sillyplayer.app.ui.ErrorDialog
import com.sillyplayer.app.ui.HomeScreen
import com.sillyplayer.app.ui.LibraryScreen
import com.sillyplayer.app.ui.ListenTogetherBanner
import com.sillyplayer.app.ui.ListenTogetherScreen
import com.sillyplayer.app.ui.LikedScreen
import com.sillyplayer.app.ui.LocalPalette
import com.sillyplayer.app.ui.MiniPlayer
import com.sillyplayer.app.ui.NavidromePlayerTheme
import com.sillyplayer.app.ui.PlayerScreen
import com.sillyplayer.app.ui.PlaylistDetailScreen
import com.sillyplayer.app.ui.SearchScreen
import com.sillyplayer.app.ui.SettingsScreen
import com.sillyplayer.app.ui.SetupScreen
import com.sillyplayer.app.ui.ThemeBackdrop
import com.sillyplayer.app.ui.ThemePickerScreen
import com.sillyplayer.app.ui.UpdateBanner
import com.sillyplayer.app.ui.UpdateDialog

data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Default.Home),
    Tab("library", "Library", Icons.Default.LibraryMusic),
    Tab("discovery", "Discovery", Icons.Default.AutoAwesome),
    Tab("search", "Search", Icons.Default.Search),
    Tab("settings", "Settings", Icons.Default.Settings)
)

/**
 * Detail screens (playlist/album/artist/liked/downloads/themes/diagnostics)
 * are an overlay stack above the tabs, same treatment the player got in
 * v2.2. As NavHost destinations they were saved/restored together with
 * their tab as one group, so returning to a tab could resurface a stale
 * detail screen instead of the tab's content. As an overlay stack, a tab
 * tap always clears it and shows the tab itself; Back pops one level.
 */
private sealed interface DetailRoute {
    data class Playlist(val id: String) : DetailRoute
    data class Album(val id: String) : DetailRoute
    data class Artist(val id: String) : DetailRoute
    data object Liked : DetailRoute
    data object Downloads : DetailRoute
    data object Themes : DetailRoute
    data object Diagnostics : DetailRoute
    data object ListenTogether : DetailRoute
    data class SharedPlaylist(val id: String) : DetailRoute
    data object Radio : DetailRoute
    data object DuetStats : DetailRoute
    data object AddMusic : DetailRoute
}

class MainActivity : ComponentActivity() {
    // v4.1 widget taps land here as extras (explicit intents from our
    // own PendingIntents only); MainContent consumes each once.
    private val pendingWidgetAction =
        mutableStateOf<com.sillyplayer.app.widget.WidgetAction?>(null)

    private fun captureWidgetAction(intent: android.content.Intent?) {
        val action = com.sillyplayer.app.widget.WidgetActions.fromIntent(intent)
        if (action != null) pendingWidgetAction.value = action
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureWidgetAction(intent)
    }

    /**
     * Android 13+ needs the notification permission at runtime. Without it
     * Media3 still runs the playback service, but the phone shows no
     * playback notification — and the notification is part of how the
     * session stays visible to the system (and to Android Auto). The result
     * is intentionally ignored: playback works either way.
     */
    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* ignored */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureWidgetAction(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val vm: AppViewModel = viewModel()
            val theme by vm.theme.collectAsState()
            val setupDone by vm.setupDone.collectAsState()
            NavidromePlayerTheme(theme) {
                MainContent(
                    vm = vm, setupDone = setupDone,
                    widgetAction = pendingWidgetAction.value,
                    onWidgetActionConsumed = { pendingWidgetAction.value = null }
                )
            }
        }
    }
}

@Composable
private fun MainContent(
    vm: AppViewModel,
    setupDone: Boolean,
    widgetAction: com.sillyplayer.app.widget.WidgetAction? = null,
    onWidgetActionConsumed: () -> Unit = {}
) {
    val p = LocalPalette.current
    val theme by vm.theme.collectAsState()
    val playerStyle by vm.playerStyle.collectAsState()
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "home"
    val playerState by vm.player.state.collectAsState()
    val syncState by vm.listenTogether.state.collectAsState()
    val vmError by vm.error.collectAsState()
    val message by vm.message.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    // v2.2: the full player is an overlay hoisted above the tab navigation,
    // NOT a NavHost destination. It used to be pushed onto whichever tab's
    // back stack opened it, and Navigation 2.7's popUpTo(saveState) +
    // restoreState saved the player together with its tab as one group and
    // restored the whole group — so returning to a tab resurfaced the player
    // instead of the tab's content. As an overlay it can never do that:
    // tapping any tab always hides it and shows that tab's own content.
    var showPlayer by remember { mutableStateOf(false) }
    var detailStack by remember { mutableStateOf<List<DetailRoute>>(emptyList()) }
    fun openDetail(route: DetailRoute) { detailStack = detailStack + route }

    // v3.3 car / landscape layout: AUTO on wide landscape screens (the
    // the head unit head unit, phone landscape), forceable in Settings. Phone
    // portrait never triggers AUTO, so the phone layout is untouched.
    val carMode by vm.carLayoutMode.collectAsState()
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val carLayout = CarLayoutMath.carLayoutActive(
        carMode, config.screenWidthDp, config.screenHeightDp
    )
    // Head units love to sleep the screen mid-song; keep it awake while
    // playing in car layout. Cleared when paused / leaving car layout.
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(carLayout, playerState.isPlaying, activity) {
        val window = activity?.window
        if (carLayout && playerState.isPlaying) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    fun selectTab(tab: Tab) {
        // Switching tabs always dismisses the player and detail overlays
        // first, so the tab's own content is what shows.
        showPlayer = false
        detailStack = emptyList()
        nav.navigate(tab.route) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Position polling only runs while the UI is visible (background
    // playback stays light). See PlayerManager.setUiVisible.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    vm.player.setUiVisible(true)
                    // v3.5: throttled, silent update check on resume
                    // (covers the head unit staying open for days), and
                    // pick up an install-permission grant.
                    vm.updater.checkAuto()
                    vm.updater.onResumed()
                    // v4.1: keep home-screen widgets truthful.
                    com.sillyplayer.app.widget.WidgetUpdater.updateAll(
                        vm.getApplication()
                    )
                }
                Lifecycle.Event.ON_STOP -> vm.player.setUiVisible(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHost.showSnackbar(it)
            vm.clearMessage()
        }
    }

    // v4.1 widget actions: open player / start mood / Smart Radio /
    // Duet Stats / explain. Signed-out starts never play — they land
    // on setup with the reason in the snackbar.
    LaunchedEffect(widgetAction, setupDone) {
        val action = widgetAction ?: return@LaunchedEffect
        onWidgetActionConsumed()
        action.message?.let { vm.showMessage(it) }
        if (!setupDone) {
            if (action.startMood != null || action.startSmart) {
                vm.showMessage("Sign in to your server first, then tap the widget again.")
            }
            return@LaunchedEffect
        }
        when {
            action.openDuet -> {
                showPlayer = false
                detailStack = listOf(DetailRoute.DuetStats)
            }
            action.startMood != null -> {
                com.sillyplayer.app.data.Mood.entries
                    .firstOrNull { it.id == action.startMood }
                    ?.let { vm.playMood(it) }
                showPlayer = true
            }
            action.startSmart -> {
                vm.startSmartRadio()
                showPlayer = true
            }
            action.openPlayer -> {
                if (playerState.currentSong != null) {
                    showPlayer = true
                } else {
                    vm.showMessage("Nothing playing yet — pick a song or a mood.")
                }
            }
        }
    }

    CompositionLocalProvider(LocalCarLayout provides carLayout) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            Column {
                if (setupDone) {
                    OfflineBanner()
                    // v3.5 update banner: non-modal strip, hidden while
                    // the full player is open so it never covers controls.
                    if (!showPlayer) UpdateBanner(vm)
                    ListenTogetherBanner(vm, onOpen = {
                        showPlayer = false
                        detailStack = listOf(DetailRoute.ListenTogether)
                    })
                }
                if (setupDone && playerState.currentSong != null && !showPlayer) {
                    MiniPlayer(
                        song = playerState.currentSong,
                        artworkUrl = playerState.queueArtUrl ?: playerState.currentSong?.let { vm.repo.artworkUrlFor(it, 200) },
                        isPlaying = playerState.isPlaying,
                        themeId = theme,
                        progress = if (playerState.durationMs > 0)
                            playerState.positionMs.toFloat() / playerState.durationMs else 0f,
                        onClick = { showPlayer = true },
                        onToggle = { vm.player.togglePlayPause() },
                        onNext = { vm.player.next() },
                        controlsEnabled = true, // v3.6 shared control
                        volume = playerState.volume,
                        muted = playerState.muted,
                        onVolumeChange = { vm.player.setUserVolume(it) },
                        onToggleMute = { vm.player.toggleMute() },
                        statusLine = when {
                            playerState.sleepTimer.active ->
                                "☾ " + com.sillyplayer.app.playback.SleepTimerMath
                                    .statusLabel(playerState.sleepTimer)
                            else -> null
                        }
                    )
                }
                if (setupDone && !carLayout) {
                    NavigationBar(containerColor = p.surface) {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { selectTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1, softWrap = false, fontSize = 11.sp, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = p.accent,
                                    selectedTextColor = p.accent,
                                    unselectedIconColor = p.muted,
                                    unselectedTextColor = p.muted,
                                    indicatorColor = p.card
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // v3.3: car layout moves navigation to a big-target side
            // rail; the wide mini-player stays along the bottom.
            if (setupDone && carLayout) {
                NavigationRail(
                    containerColor = p.surface,
                    modifier = Modifier.width(CarLayoutMath.RAIL_WIDTH_DP.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement
                            .spacedBy(8.dp, Alignment.CenterVertically)
                    ) {
                        TABS.forEach { tab ->
                            NavigationRailItem(
                                selected = route == tab.route,
                                onClick = { selectTab(tab) },
                                icon = {
                                    Icon(
                                        tab.icon, contentDescription = tab.label,
                                        modifier = Modifier.size(30.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        tab.label, maxLines = 1, softWrap = false,
                                        fontSize = 12.sp, overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = p.accent,
                                    selectedTextColor = p.accent,
                                    unselectedIconColor = p.muted,
                                    unselectedTextColor = p.muted,
                                    indicatorColor = p.card
                                )
                            )
                        }
                    }
                }
            }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
        ) {
            // v2.6: themed backdrop (gradient + animated motifs for the
            // five new themes, flat colour for the old six). Screens draw
            // transparently over it; animation is RESUMED-gated and
            // draw-phase only (see ThemeDecor.kt).
            // Covered backdrops don't animate (detail/player draw their own).
            ThemeBackdrop(theme, animated = detailStack.isEmpty() && !showPlayer,
                speed = if (playerState.isPlaying) 1f else 0.35f)
            NavHost(
                navController = nav,
                startDestination = if (setupDone) "home" else "setup"
            ) {
                composable("setup") {
                    SetupScreen(vm = vm) { nav.navigate("home") { popUpTo("setup") { inclusive = true } } }
                }
                composable("home") {
                    HomeScreen(
                        vm,
                        onOpenPlaylist = { openDetail(DetailRoute.Playlist(it)) },
                        onOpenListenTogether = { openDetail(DetailRoute.ListenTogether) },
                        onOpenShared = { openDetail(DetailRoute.SharedPlaylist(it)) },
                        onOpenRadio = { openDetail(DetailRoute.Radio) },
                        onOpenDuet = { openDetail(DetailRoute.DuetStats) },
                        onOpenAddMusic = { openDetail(DetailRoute.AddMusic) }
                    )
                }
                composable("library") {
                    LibraryScreen(
                        vm,
                        onOpenArtist = { openDetail(DetailRoute.Artist(it)) },
                        onOpenAlbum = { openDetail(DetailRoute.Album(it)) },
                        onOpenPlaylist = { openDetail(DetailRoute.Playlist(it)) },
                        onOpenLiked = { openDetail(DetailRoute.Liked) },
                        onOpenDownloads = { openDetail(DetailRoute.Downloads) },
                        onOpenShared = { openDetail(DetailRoute.SharedPlaylist(it)) }
                    )
                }
                composable("discovery") {
                    DiscoveryScreen(vm, onOpenPlaylist = { openDetail(DetailRoute.Playlist(it)) })
                }
                composable("search") {
                    SearchScreen(
                        vm,
                        onOpenArtist = { openDetail(DetailRoute.Artist(it)) },
                        onOpenAlbum = { openDetail(DetailRoute.Album(it)) }
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        vm,
                        onOpenSetup = { nav.navigate("setup") },
                        onOpenThemes = { openDetail(DetailRoute.Themes) },
                        onOpenDownloads = { openDetail(DetailRoute.Downloads) },
                        onOpenDiagnostics = { openDetail(DetailRoute.Diagnostics) },
                        onOpenDuet = { openDetail(DetailRoute.DuetStats) }
                    )
                }
            }
            // Detail overlay stack above the tabs, below the player.
            // Back pops one level; a tab tap clears the whole stack.
            detailStack.lastOrNull()?.let { route ->
                BackHandler { detailStack = detailStack.dropLast(1) }
                Box(modifier = Modifier.fillMaxSize()) {
                    ThemeBackdrop(theme, speed = if (playerState.isPlaying) 1f else 0.35f)
                    when (route) {
                        is DetailRoute.Playlist -> PlaylistDetailScreen(
                            vm, route.id,
                            onBack = { detailStack = detailStack.dropLast(1) }
                        )
                        is DetailRoute.Album -> AlbumDetailScreen(vm, route.id)
                        is DetailRoute.Artist -> ArtistDetailScreen(
                            vm, route.id,
                            onOpenAlbum = { openDetail(DetailRoute.Album(it)) }
                        )
                        DetailRoute.Liked -> LikedScreen(vm)
                        DetailRoute.Downloads -> DownloadsScreen(vm)
                        DetailRoute.Themes -> ThemePickerScreen(vm)
                        DetailRoute.Diagnostics -> DiagnosticsScreen(vm)
                        DetailRoute.ListenTogether -> ListenTogetherScreen(
                            vm,
                            onBack = { detailStack = detailStack.dropLast(1) },
                            onOpenDuet = { openDetail(DetailRoute.DuetStats) }
                        )
                        DetailRoute.DuetStats -> DuetStatsScreen(
                            vm,
                            onBack = { detailStack = detailStack.dropLast(1) }
                        )
                        is DetailRoute.SharedPlaylist -> SharedPlaylistDetailScreen(
                            vm, route.id,
                            onBack = { detailStack = detailStack.dropLast(1) }
                        )
                        DetailRoute.Radio -> RadioScreen(vm)
                        DetailRoute.AddMusic -> AddMusicScreen(
                            vm,
                            onBack = { detailStack = detailStack.dropLast(1) }
                        )
                    }
                }
            }
            // Full player as a dismissible overlay above the tabs (v2.2).
            // System Back dismisses it first; tab taps dismiss it too.
            if (showPlayer) {
                BackHandler(onBack = { showPlayer = false })
                Box(modifier = Modifier.fillMaxSize()) {
                    // The aquarium and the vaporwave scene draw their
                    // own full-screen scene; skip backdrop motion.
                    ThemeBackdrop(
                        theme,
                        speed = if (playerState.isPlaying) 1f else 0.35f,
                        animated = playerStyle != com.sillyplayer.app.data.PlayerStyle.FRUTIGER_AQUARIUM &&
                            playerStyle != com.sillyplayer.app.data.PlayerStyle.VAPORWAVE_RIDE
                    )
                    PlayerScreen(vm)
                }
            }
            // v4.1 sleep dimming: a touch-transparent veil over the
            // content (not the mini player/nav, so cancelling stays
            // easy; dialogs draw above it and stay readable).
            val dimAlpha = com.sillyplayer.app.playback.SleepTimerMath
                .dimAlpha(playerState.sleepTimer)
            if (dimAlpha > 0f) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha))
                )
            }
        }
        }
    }
    } // CompositionLocalProvider(LocalCarLayout)

    vmError?.let { err ->
        ErrorDialog(error = err, serverHost = vm.repo.serverHost(), onDismiss = { vm.clearError() })
    }
    playerState.playbackError?.let { err ->
        ErrorDialog(error = err, serverHost = vm.repo.serverHost(), onDismiss = { vm.player.clearPlaybackError() })
    }
    // v3.5: update dialog (opens from the banner or Settings check).
    UpdateDialog(vm)
}

/**
 * Thin strip above the mini player when the phone has no network, so the
 * "Offline" state is obvious instead of songs silently failing to load.
 * Polled every 5 seconds while the UI is visible.
 */
@Composable
private fun OfflineBanner() {
    val context = LocalContext.current
    var online by remember { mutableStateOf(isOnline(context)) }
    // Poll only while the UI is started — no background wakeups for a
    // banner nobody can see.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                online = isOnline(context)
                delay(5000)
            }
        }
    }
    if (!online) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF5A4A28))
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Offline — playing downloaded music",
                color = Color(0xFFF5E6C8), fontSize = 12.sp,
                maxLines = 1, softWrap = false
            )
        }
    }
}
