package com.music.bitchord

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.session.MediaController
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.LocalArtwork
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.canvas.AppleArtistArtRepository
import com.music.bitchord.data.canvas.keyColors
import com.music.bitchord.data.listentogether.JamInviteLink
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeSections
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AppTelemetry
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.data.settings.LocalMusicSort
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.toGroup
import com.music.bitchord.download.Downloads
import com.music.bitchord.playback.MusicLink
import com.music.bitchord.playback.PlayerDeepLink
import com.music.bitchord.playback.QueueScreenUndo
import com.music.bitchord.playback.autoplayEnabledFor
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerReads
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.SearchSource
import com.music.bitchord.ui.app.AppBottomChromeBars
import com.music.bitchord.ui.app.AppBrowseActionsHost
import com.music.bitchord.ui.app.AppChromeDialogsHost
import com.music.bitchord.ui.app.AppExternalLinkEffect
import com.music.bitchord.ui.app.AppLyricsLoaderEffect
import com.music.bitchord.ui.app.AppOnboardingAndAuthOverlays
import com.music.bitchord.ui.app.AppPageHost
import com.music.bitchord.ui.app.AppPageSongMenus
import com.music.bitchord.ui.app.AppPlaybackActions
import com.music.bitchord.ui.app.AppPlaylistPickersHost
import com.music.bitchord.ui.app.AppPortraitNowPlayingSheet
import com.music.bitchord.ui.app.AppReplayOverlays
import com.music.bitchord.ui.app.AppShellState
import com.music.bitchord.ui.app.AppSongMenuBody
import com.music.bitchord.ui.app.AppTopChromeBar
import com.music.bitchord.ui.app.AppVersionSyncEffect
import com.music.bitchord.ui.app.DETAIL_TITLE_DROP
import com.music.bitchord.ui.app.FullVideoModeEffect
import com.music.bitchord.ui.app.LocalDetailSyncEffects
import com.music.bitchord.ui.app.PageBackdropCaptureEffect
import com.music.bitchord.ui.app.PlayerWindowEffects
import com.music.bitchord.ui.app.TAB_HOME
import com.music.bitchord.ui.app.TAB_LIBRARY
import com.music.bitchord.ui.app.TAB_LOCAL
import com.music.bitchord.ui.app.TAB_SEARCH
import com.music.bitchord.ui.app.buildBottomTabs
import com.music.bitchord.ui.app.effectiveBrowseId
import com.music.bitchord.ui.app.explainedDownloadExclusions
import com.music.bitchord.ui.app.isDeviceFolder
import com.music.bitchord.ui.app.localPlaylistShelfItems
import com.music.bitchord.ui.app.rememberAppShellState
import com.music.bitchord.ui.app.rememberDownloadStarter
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.LocalLiquidGlassEnabled
import com.music.bitchord.ui.components.QueueActionNotice
import com.music.bitchord.ui.components.VolumeHud
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.music.bitchord.ui.components.handleDacVolumeKey
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.topBarContentPadding
import com.music.bitchord.ui.navigation.AppDestination
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.performance.resolvePerformanceRefreshRate
import com.music.bitchord.ui.player.MusicVideoEngine
import com.music.bitchord.ui.rememberIsForeground
import com.music.bitchord.ui.replay.cards
import com.music.bitchord.ui.replay.rememberReplayState
import com.music.bitchord.ui.replay.year.rememberReplayYear
import com.music.bitchord.ui.screens.ReplayYearBadge
import com.music.bitchord.ui.screens.rememberLocalPlaylistExportLauncher
import com.music.bitchord.ui.screens.rememberLocalPlaylistImportLauncher
import com.music.bitchord.ui.screens.songSortForBrowseId
import com.music.bitchord.ui.theme.BitChordTheme
import com.music.bitchord.ui.theme.SystemBarIcons
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.utils.rememberIosOverscrollFactory
import kotlinx.coroutines.delay

internal fun shouldSkipAfterDislike(
    previousStatus: LikeStatus,
    targetVideoId: String,
    currentVideoId: String?,
): Boolean = previousStatus != LikeStatus.DISLIKE && targetVideoId == currentVideoId

/**
 * [shown] keeps [page]'s own order: every entry is the page's, in the page's
 * sequence, though a search may have left some out. A sort breaks that, and
 * then the page snapshot can't stand in for the list on screen (#1141).
 */
internal fun inPageOrder(shown: List<String>, page: List<String>): Boolean {
    val rest = page.iterator()
    return shown.all { key -> rest.asSequence().any { it == key } }
}

class MainActivity : AppCompatActivity() {

    override fun onStart() {
        super.onStart()
        AppTelemetry.pingIfDue(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // Before the composition, so a cold launch from a widget's artwork has
        // the request already standing by the time BitChordApp first reads it.
        PlayerDeepLink.consume(intent)
        JamInviteLink.consume(intent)
        // Likewise for a link tapped or shared from another app — see [MusicLink].
        MusicLink.consume(intent)
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val highPerformance by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
            val liquidGlassEnabled by AppSettings.liquidGlass.collectAsStateWithLifecycle()
            val iosOverscrollFactory = rememberIosOverscrollFactory()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val composeView = LocalView.current
            LaunchedEffect(highPerformance, performanceRefreshRate, composeView) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
            }
            val darkTheme = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED -> true
            }
            BitChordTheme(darkTheme = darkTheme, amoled = theme == ThemeMode.AMOLED, font = appFont) {
                val windowBackground = MaterialTheme.colorScheme.background
                val paintBackdrop: ContentDrawScope.() -> Unit = remember(windowBackground) {
                    {
                        drawRect(windowBackground)
                        drawContent()
                    }
                }
                val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)
                CompositionLocalProvider(
                    LocalOverscrollFactory provides iosOverscrollFactory,
                    LocalLiquidGlassEnabled provides liquidGlassEnabled,
                    LocalAppBackdrop provides appBackdrop,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(windowBackground),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            BitChordApp(
                                darkTheme = darkTheme,
                                windowWidth = maxWidth,
                                windowHeight = maxHeight,
                                appBackdrop = appBackdrop,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val supportedRefreshRate = composeView.display.resolvePerformanceRefreshRate(refreshRate)
        window.attributes = window.attributes.apply {
            preferredRefreshRate = if (enabled) supportedRefreshRate.toFloat() else 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                supportedRefreshRate.toFloat()
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        JamInviteLink.consume(intent)
        MusicLink.consume(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BitChordApp(
    darkTheme: Boolean,
    windowWidth: Dp,
    windowHeight: Dp,
    appBackdrop: LayerBackdrop,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val hostActivity = context as? Activity
    val scope = rememberCoroutineScope()
    val shell = rememberAppShellState()

    val glassActive = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val glassSamplesBackdrop = glassActive && !reduceDynamicBlur

    val appModeState = AppSettings.appMode.collectAsStateWithLifecycle()
    val localOnlyState = remember { derivedStateOf { appModeState.value == AppMode.LOCAL_ONLY } }
    val localOnly = localOnlyState.value
    val nowPlayingLayout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
    val reducePlayerMotionState = AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reducePlayerMotion = reducePlayerMotionState.value
    val activeDock = shell.playerDock.takeIf { !reducePlayerMotion }

    val appForeground = rememberIsForeground()
    val artworkMotion = appForeground && !shell.showNowPlaying
    val coveredByPlayer by remember {
        derivedStateOf { shell.showNowPlaying && shell.playerDock.attached && shell.playerDock.openFraction() >= 1f }
    }

    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    val navigator = viewModel.navigator
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
    val topEntry = navigator.visibleEntry(detailStack.size)
    val artistShelfRoute = topEntry?.route as? AppRoute.ArtistShelf
    val visibleEntry = topEntry?.takeIf { artistShelfRoute == null }
    val detailActiveShelf = artistShelfRoute?.shelf
    val route = visibleEntry?.route
    val topDetail = detailStack.lastOrNull()
    val detail = topDetail?.takeIf { visibleEntry == null }
    val selectedMoodGenre by viewModel.selectedMoodGenre.collectAsStateWithLifecycle()
    val localRootPage by viewModel.localRootPage.collectAsStateWithLifecycle()
    val activeLocalPage = detail ?: localRootPage.takeIf {
        route == null && selectedMoodGenre == null && shell.selectedTab == TAB_LOCAL
    }
    val isLocalDetail = activeLocalPage?.browseId.isDeviceFolder()
    val isLocalArtistDetail = detail != null && LocalGroups.isArtist(detail.browseId)
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST && !isLocalArtistDetail

    val searchScopeKey = topDetail?.browseId ?: if (shell.selectedTab == TAB_LOCAL) "local:all" else null
    shell.detailSearchingBacking = rememberSaveable(searchScopeKey) { mutableStateOf(false) }

    val signedInState = viewModel.signedIn.collectAsStateWithLifecycle()
    val signedIn = signedInState.value
    val account by viewModel.account.collectAsStateWithLifecycle()
    val updateNotice by viewModel.updateAvailable.collectAsStateWithLifecycle()
    val topPicksState = viewModel.topPicks.collectAsStateWithLifecycle()
    val likeStatusesState = viewModel.likeStatuses.collectAsStateWithLifecycle()
    val offlineLikedState = OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val offlinePlaylistGroups = remember(offlinePlaylists) { offlinePlaylists.map { it.toGroup() } }
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val savedCollectionsState = Downloads.collections.collectAsStateWithLifecycle()
    val savedCollections = savedCollectionsState.value
    val downloadedReleases = remember(savedCollections, savedDownloads) { Downloads.savedReleases() }
    val localPlaylists by LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val localPlaylistItems = localPlaylistShelfItems(localPlaylists)
    val localMusicScanModeState = AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    val localMusicScanMode = localMusicScanModeState.value
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()

    val controller = rememberMediaController()
    val player = rememberPlayerReads(controller)
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val autoplayEnabled = autoplayEnabledFor(partyState, autoplay)
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy by remember(player, awaitingPartyStart) {
        derivedStateOf { player.isLoading || awaitingPartyStart }
    }
    val controlsLocked = partyState.controlsLocked

    val importLocalPlaylist = rememberLocalPlaylistImportLauncher()
    val exportLocalPlaylist = rememberLocalPlaylistExportLauncher()
    val startDownload = rememberDownloadStarter(
        context = context,
        scope = scope,
        explainedDownloadExclusions = explainedDownloadExclusions,
        onAddonLeftOut = { shell.chromeModals.addonLeftOutOfDownload = it },
    )
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = shell.pendingLocalScan
        shell.pendingLocalScan = null
        if (granted) {
            if (pending != null) {
                viewModel.startLocalScanFolders(pending.first, pending.second, pending.third)
            } else {
                viewModel.refreshLocalLibraryIfConfigured()
            }
            viewModel.reloadLocalDetail("local:all")
            viewModel.reloadLocalDetail("local:downloads")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, context.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val launchMediaPermission: () -> Unit = { mediaPermissionLauncher.launch(mediaPermission) }

    val homeLabel = stringResource(R.string.home)
    val exploreLabel = stringResource(R.string.explore)
    val libraryLabel = stringResource(R.string.library)
    val localMusicLabel = stringResource(R.string.local_music)
    val searchLabel = stringResource(R.string.search)
    val historyLabel = stringResource(R.string.history)
    val replayLabel = stringResource(R.string.replay)
    val queueLabel = stringResource(R.string.queue)
    val sharedLinkLabel = stringResource(R.string.shared_link)
    val openedFileLabel = stringResource(R.string.opened_file)
    val hostOnlyMessage = stringResource(R.string.listen_together_host_only_notice)
    val removedFromCacheMessage = stringResource(R.string.removed_from_cache)

    val visibleTabIds = remember(localOnly) {
        if (localOnly) listOf(TAB_LOCAL, TAB_LIBRARY, TAB_SEARCH)
        else listOf(TAB_HOME, TAB_LIBRARY, TAB_LOCAL, TAB_SEARCH)
    }
    val selectedBarIndex = visibleTabIds.indexOf(shell.selectedTab).coerceAtLeast(0)
    val tabs = remember(localOnly, homeLabel, libraryLabel, localMusicLabel, searchLabel) {
        buildBottomTabs(localOnly, homeLabel, libraryLabel, localMusicLabel, searchLabel)
    }

    val actions = remember(context, scope, viewModel, shell) {
        AppPlaybackActions(
            context = context,
            scope = scope,
            viewModel = viewModel,
            shell = shell,
            signedInState = signedInState,
            localOnlyState = localOnlyState,
            likeStatusesState = likeStatusesState,
            offlineLikedState = offlineLikedState,
            savedCollectionsState = savedCollectionsState,
            topPicksState = topPicksState,
            localMusicScanModeState = localMusicScanModeState,
            reducePlayerMotionState = reducePlayerMotionState,
        )
    }
    actions.controller = controller
    actions.player = player
    actions.topDetail = topDetail
    actions.detail = detail
    actions.route = route
    actions.selectedMoodGenre = selectedMoodGenre
    actions.visibleTabIds = visibleTabIds
    actions.hostOnlyMessage = hostOnlyMessage
    actions.removedFromCacheMessage = removedFromCacheMessage
    actions.queueLabel = queueLabel
    actions.searchLabel = searchLabel
    actions.startDownload = startDownload
    actions.launchMediaPermission = launchMediaPermission

    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { songSortForBrowseId(it, detailSongSorts) } ?: com.music.bitchord.data.settings.SongSort.DEFAULT
    val downloadedMusicSort by AppSettings.downloadedMusicSort.collectAsStateWithLifecycle()
    val localMusicSort by AppSettings.localMusicSort.collectAsStateWithLifecycle()
    val downloadedMusicViewType by AppSettings.downloadedMusicViewType.collectAsStateWithLifecycle()
    val localMusicViewType by AppSettings.localMusicViewType.collectAsStateWithLifecycle()
    val folderSortOf: (String) -> LocalMusicSort = { id ->
        if (id == "local:downloads") downloadedMusicSort else localMusicSort
    }
    val folderViewTypeOf: (String) -> LibraryViewType = { id ->
        val st = shell.localFolderStates[id]
        st?.viewTypes?.get(st.tab)
            ?: if (id == "local:downloads") downloadedMusicViewType else localMusicViewType
    }

    val currentListState = when {
        route == AppRoute.Explore && detail == null ->
            if (selectedMoodGenre == null) shell.exploreListState else shell.moodGenreListState
        route == AppRoute.Radio && detail == null -> shell.chromeModals.radioListState
        shell.selectedTab == TAB_HOME -> shell.homeListState
        shell.selectedTab == TAB_LIBRARY -> shell.libraryListState
        shell.selectedTab == TAB_LOCAL -> shell.localTabListState
        else -> shell.searchListState
    }
    val homePull = rememberPullToRefreshState()
    val explorePull = rememberPullToRefreshState()
    val libraryPull = rememberPullToRefreshState()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val currentFeed = when {
        route == AppRoute.Explore && detail == null && selectedMoodGenre == null -> MainViewModel.Feed.EXPLORE
        route == AppRoute.Radio && detail == null -> MainViewModel.Feed.MIXES
        route != null || detail != null -> null
        shell.selectedTab == TAB_HOME -> MainViewModel.Feed.HOME
        shell.selectedTab == TAB_LIBRARY -> MainViewModel.Feed.LIBRARY
        else -> null
    }
    val currentPull = when (currentFeed) {
        MainViewModel.Feed.HOME -> homePull
        MainViewModel.Feed.EXPLORE -> explorePull
        MainViewModel.Feed.LIBRARY -> libraryPull
        MainViewModel.Feed.MIXES -> explorePull
        null -> null
    }
    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val scrolled by remember(currentListState, shell.selectedTab, route, detailTitleDrop) {
        derivedStateOf {
            val threshold = if (route == null && shell.selectedTab == TAB_LOCAL) detailTitleDrop else 24f
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > threshold
        }
    }
    val replayEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Replay }?.id
    val replayListState = remember(replayEntryId, shell.replayLandingPage) { LazyListState() }
    val replayScrolled by remember(replayListState) {
        derivedStateOf {
            replayListState.firstVisibleItemIndex > 0 || replayListState.firstVisibleItemScrollOffset > 24
        }
    }
    val detailListState = topDetail?.browseId?.let { browseId ->
        shell.detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 || detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )
    val isDetailVisible = detail != null &&
        (detail.type == BrowseType.ALBUM ||
            detail.type == BrowseType.PLAYLIST ||
            detail.type == BrowseType.ARTIST ||
            isLocalArtistDetail) &&
        !isLocalDetail
    val detailPalette = rememberDetailChromePalette(topDetail)
    val chromePageColor = if (isDetailVisible) {
        if (isLocalArtistDetail) detailPalette.wash else detailPalette.background
    } else {
        MaterialTheme.colorScheme.background
    }

    val replayOpen = route == AppRoute.Replay || shell.replayStory != null || shell.showReplayShare ||
        (shell.selectedTab == TAB_LIBRARY && detail == null && route == null)
    val replayPageOpen = replayEntryId != null || shell.replayStory != null || shell.showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    val replayYear = rememberReplayYear(active = shell.selectedTab == TAB_HOME || shell.yearStoryOpen)
    val replayYearDescription = replayYear?.let { stringResource(R.string.replay_year_open, it.year.toString()) }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { shell.yearStoryOpen = true },
            )
        }
    }
    val replayCards = remember(replay.summary) {
        replay.summary?.takeUnless { it.isEmpty }?.cards(context).orEmpty()
    }

    val playerSong = rememberBackfilledPlayerSong(player.song, shell.showNowPlaying, shell, player.queueIndex)

    AppShellLifecycleEffects(
        shell = shell,
        viewModel = viewModel,
        actions = actions,
        controller = controller,
        player = player,
        hostActivity = hostActivity,
        darkTheme = darkTheme,
        appForeground = appForeground,
        onboardingVisible = onboardingVisible,
        localOnly = localOnly,
        signedIn = signedIn,
        route = route,
        visibleEntryPresent = visibleEntry != null,
        detail = detail,
        topDetail = topDetail,
        detailStack = detailStack,
        currentFeed = currentFeed,
        updateNotice = updateNotice,
        nowPlayingLayout = nowPlayingLayout,
        savedDownloads = savedDownloads,
        savedCollections = savedCollections,
        offlinePlaylists = offlinePlaylists,
        localPlaylists = localPlaylists,
        webdavUrl = webdavUrl,
        sharedLinkLabel = sharedLinkLabel,
        searchLabel = searchLabel,
        openedFileLabel = openedFileLabel,
    )

    val defaultTab = if (localOnly) TAB_LOCAL else TAB_HOME
    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() ||
        selectedMoodGenre != null || shell.selectedTab != defaultTab
    val playerRaised = shell.showNowPlaying && playerSong != null

    val songMenuBody: @Composable (Song) -> Unit = { heldSong ->
        AppSongMenuBody(
            heldSong = heldSong,
            shell = shell,
            viewModel = viewModel,
            actions = actions,
            player = player,
            controller = controller,
            detail = detail,
            signedIn = signedIn,
            localOnly = localOnly,
            controlsLocked = controlsLocked,
            webdavUrl = webdavUrl,
            localPlaylists = localPlaylists,
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        AppBackHandlers(
            shell = shell,
            canGoBack = canGoBack,
            onGoBack = actions::goBack,
            replayDrawable = replay.summary?.isEmpty == false,
        )

        Row(
            Modifier
                .fillMaxSize()
                .snapshotBackdropSource(shell.pageBackdrop, floor = MaterialTheme.colorScheme.background),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AppPageHost(
                    shell = shell,
                    viewModel = viewModel,
                    actions = actions,
                    player = player,
                    controller = controller,
                    windowWidth = windowWidth,
                    windowHeight = windowHeight,
                    appBackdrop = appBackdrop,
                    reduceDynamicBlur = reduceDynamicBlur,
                    glassActive = glassActive,
                    glassSamplesBackdrop = glassSamplesBackdrop,
                    reducePlayerMotion = reducePlayerMotion,
                    artworkMotion = artworkMotion,
                    localOnly = localOnly,
                    signedIn = signedIn,
                    account = account,
                    visibleEntry = visibleEntry,
                    detail = detail,
                    detailStack = detailStack,
                    detailActiveShelf = detailActiveShelf,
                    localRootPage = localRootPage,
                    activeLocalPage = activeLocalPage,
                    selectedMoodGenre = selectedMoodGenre,
                    refreshing = refreshing,
                    homePull = homePull,
                    explorePull = explorePull,
                    libraryPull = libraryPull,
                    listPadding = listPadding,
                    replay = replay,
                    setReplayPeriod = setReplayPeriod,
                    replayCards = replayCards,
                    replayYearBadge = replayYearBadge,
                    replayListState = replayListState,
                    detailSongSorts = detailSongSorts,
                    folderSortOf = folderSortOf,
                    folderViewTypeOf = folderViewTypeOf,
                    localMusicScanMode = localMusicScanMode,
                    webdavUrl = webdavUrl,
                    savedCollections = savedCollections,
                    offlinePlaylistGroups = offlinePlaylistGroups,
                    downloadedReleases = downloadedReleases,
                    localPlaylistItems = localPlaylistItems,
                    importLocalPlaylist = importLocalPlaylist,
                    launchMediaPermission = launchMediaPermission,
                    topPicks = topPicksState.value,
                    exploreLabel = exploreLabel,
                    historyLabel = historyLabel,
                    replayLabel = replayLabel,
                    searchLabel = searchLabel,
                )

                AppTopChromeBar(
                    shell = shell,
                    viewModel = viewModel,
                    actions = actions,
                    route = route,
                    detail = detail,
                    activeLocalPage = activeLocalPage,
                    detailActiveShelf = detailActiveShelf,
                    selectedMoodGenre = selectedMoodGenre,
                    isDetailVisible = isDetailVisible,
                    isLocalDetail = isLocalDetail,
                    isLocalArtistDetail = isLocalArtistDetail,
                    isReleaseDetail = isReleaseDetail,
                    chromePageColor = chromePageColor,
                    reduceDynamicBlur = reduceDynamicBlur,
                    glassActive = glassActive,
                    progressiveBlur = progressiveBlur,
                    localOnly = localOnly,
                    signedIn = signedIn,
                    account = account,
                    tabs = tabs,
                    selectedBarIndex = selectedBarIndex,
                    exploreLabel = exploreLabel,
                    scrolled = scrolled,
                    replayScrolled = replayScrolled,
                    detailScrolled = detailScrolled,
                    currentFeed = currentFeed,
                    refreshing = refreshing,
                    currentPull = currentPull,
                    updateNotice = updateNotice,
                    songSort = songSort,
                )

                AppBottomChromeBars(
                    shell = shell,
                    actions = actions,
                    player = player,
                    controller = controller,
                    windowWidth = windowWidth,
                    windowHeight = windowHeight,
                    chromePageColor = chromePageColor,
                    glassActive = glassActive,
                    nowPlayingLayout = nowPlayingLayout,
                    activeDock = activeDock,
                    reducePlayerMotion = reducePlayerMotion,
                    playPauseBusy = playPauseBusy,
                    controlsLocked = controlsLocked,
                    tabs = tabs,
                    selectedBarIndex = selectedBarIndex,
                    route = route,
                    detail = detail,
                    selectedMoodGenre = selectedMoodGenre,
                    currentListState = currentListState,
                )
            }
        }

        PageBackdropCaptureEffect(
            shell = shell,
            playerRaised = playerRaised,
            reduceDynamicBlur = reduceDynamicBlur,
        )

        if (playerRaised) {
            AppPortraitNowPlayingSheet(
                playerSong = playerSong!!,
                shell = shell,
                viewModel = viewModel,
                actions = actions,
                player = player,
                controller = controller,
                windowWidth = windowWidth,
                windowHeight = windowHeight,
                hostActivity = hostActivity,
                nowPlayingLayout = nowPlayingLayout,
                activeDock = activeDock,
                reducePlayerMotion = reducePlayerMotion,
                reduceDynamicBlur = reduceDynamicBlur,
                playPauseBusy = playPauseBusy,
                signedIn = signedIn,
                localOnly = localOnly,
                account = account,
                autoplayEnabled = autoplayEnabled,
                queueLabel = queueLabel,
                songMenuBody = songMenuBody,
            )
        }

        AppReplayOverlays(
            shell = shell,
            replay = replay,
            replayYear = replayYear,
            account = account,
        )

        AppPageSongMenus(
            shell = shell,
            viewModel = viewModel,
            actions = actions,
            playerRaised = playerRaised,
            songMenuBody = songMenuBody,
        )

        AppPlaylistPickersHost(
            shell = shell,
            viewModel = viewModel,
            signedIn = signedIn,
            offlinePlaylists = offlinePlaylists,
        )

        AppBrowseActionsHost(
            shell = shell,
            viewModel = viewModel,
            actions = actions,
            controller = controller,
            detail = detail,
            signedIn = signedIn,
            localPlaylists = localPlaylists,
            exportLocalPlaylist = exportLocalPlaylist,
        )

        AppOnboardingAndAuthOverlays(
            shell = shell,
            viewModel = viewModel,
            onboardingShown = onboardingShown,
            signedIn = signedIn,
            account = account,
        )

        AppChromeDialogsHost(
            shell = shell,
            viewModel = viewModel,
            controller = controller,
            onboardingComplete = onboardingComplete,
            updateNotice = updateNotice,
            detail = detail,
            activeLocalPage = activeLocalPage,
            detailListState = detailListState,
            isLocalArtistDetail = isLocalArtistDetail,
            songSort = songSort,
            folderSortOf = folderSortOf,
            folderViewTypeOf = folderViewTypeOf,
            localMusicScanMode = localMusicScanMode,
            importLocalPlaylist = importLocalPlaylist,
            launchMediaPermission = launchMediaPermission,
            playerRaised = playerRaised,
        )
    }
}

@Composable
private fun rememberDetailChromePalette(topDetail: DetailPage?) = run {
    val appleArtVersion by AppleArtistArtRepository.updates.collectAsStateWithLifecycle()
    val detailApple = remember(topDetail?.browseId, topDetail?.type, appleArtVersion) {
        topDetail?.takeIf { it.type == BrowseType.ARTIST }
            ?.let { AppleArtistArtRepository.cached(it.browseId) }
    }
    val detailFallbackArt = remember(topDetail?.browseId, topDetail?.thumbnailUrl, topDetail?.songs) {
        topDetail?.thumbnailUrl?.takeIf {
            it.isNotBlank() && !LocalArtwork.isKnownMissing(it)
        } ?: (topDetail?.songs as? UiState.Success)?.data?.let(LocalGroups::bestCover)
    }
    rememberArtworkPalette(
        imageUrl = detailApple?.heroUrl ?: detailFallbackArt,
        keyColors = detailApple?.keyColors(),
    )
}

@Composable
private fun rememberBackfilledPlayerSong(
    currentSong: Song?,
    playerShowing: Boolean,
    shell: AppShellState,
    queueIndex: Int,
): Song? {
    var links by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(currentSong?.videoId, playerShowing) {
        links = null
        shell.linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = currentSong ?: return@LaunchedEffect
        if (current.albumId != null && current.artistId != null) return@LaunchedEffect
        shell.linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        shell.linksLoading = false
    }
    val playerSong = currentSong?.let { current ->
        val extra = links?.takeIf { it.videoId == current.videoId } ?: return@let current
        current.copy(
            artistId = current.artistId ?: extra.artistId,
            albumId = current.albumId ?: extra.albumId,
            albumName = current.albumName ?: extra.albumName,
        )
    }
    LaunchedEffect(playerSong) {
        if (playerSong != null &&
            shell.chromeModals.songActions?.videoId == playerSong.videoId &&
            (!shell.menuFromQueue || shell.menuQueueIndex == queueIndex)
        ) {
            shell.chromeModals.songActions = playerSong
        }
    }
    return playerSong
}

@Composable
private fun AppBackHandlers(
    shell: AppShellState,
    canGoBack: Boolean,
    onGoBack: () -> Unit,
    replayDrawable: Boolean,
) {
    val modals = shell.chromeModals
    // Back handlers answer newest-registered first, so this exact order is the
    // precedence order from lowest (page stack) to highest (root alerts).
    BackHandler(enabled = canGoBack, onBack = onGoBack)
    BackHandler(enabled = replayDrawable && shell.replayStory != null && !shell.showReplayShare) { shell.replayStory = null }
    BackHandler(enabled = replayDrawable && shell.showReplayShare) { shell.showReplayShare = false }
    BackHandler(enabled = shell.showUpdateDialog) { shell.showUpdateDialog = false }
    BackHandler(enabled = modals.showListenBrainzLogin) { modals.showListenBrainzLogin = false }
    BackHandler(enabled = modals.discordDialog != null) { modals.discordDialog = null }
    BackHandler(enabled = modals.editingSource != null) { modals.editingSource = null }
    BackHandler(enabled = modals.choosingSourceQuality != null) { modals.choosingSourceQuality = null }
    BackHandler(enabled = modals.editingPartyServer) { modals.editingPartyServer = false }
    BackHandler(enabled = modals.editingSignatureApi) { modals.editingSignatureApi = false }
}

@Composable
private fun AppShellLifecycleEffects(
    shell: AppShellState,
    viewModel: MainViewModel,
    actions: AppPlaybackActions,
    controller: MediaController?,
    player: com.music.bitchord.playback.PlayerReads,
    hostActivity: Activity?,
    darkTheme: Boolean,
    appForeground: Boolean,
    onboardingVisible: Boolean,
    localOnly: Boolean,
    signedIn: Boolean,
    route: AppRoute?,
    visibleEntryPresent: Boolean,
    detail: DetailPage?,
    topDetail: DetailPage?,
    detailStack: List<DetailPage>,
    currentFeed: MainViewModel.Feed?,
    updateNotice: AppUpdateChecker.UpdateInfo?,
    nowPlayingLayout: com.music.bitchord.data.settings.NowPlayingLayout,
    savedDownloads: Map<String, String>,
    savedCollections: Map<String, *>,
    offlinePlaylists: List<com.music.bitchord.data.OfflinePlaylist>,
    localPlaylists: List<com.music.bitchord.data.spotify.LocalPlaylist>,
    webdavUrl: String,
    sharedLinkLabel: String,
    searchLabel: String,
    openedFileLabel: String,
) {
    val context = LocalContext.current
    val navigator = viewModel.navigator

    SideEffect { VolumeHud.suppressed = shell.showNowPlaying }

    LaunchedEffect(shell.selectedTab) {
        if (shell.selectedTab == TAB_LOCAL) viewModel.refreshLocalLibraryIfConfigured()
    }
    LaunchedEffect(appForeground) {
        if (appForeground) viewModel.refreshTopPicksIfStale()
    }
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            shell.showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    LaunchedEffect(shell.listenTogetherAfterPlayer, shell.showNowPlaying) {
        if (shell.listenTogetherAfterPlayer && !shell.showNowPlaying) {
            withFrameNanos { }
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
            shell.listenTogetherAfterPlayer = false
        }
    }
    LaunchedEffect(appForeground) {
        if (!appForeground) {
            shell.leftForeground = true
        } else if (shell.leftForeground) {
            shell.leftForeground = false
            viewModel.onAppForegroundReturn(
                openBrowseId = detail?.browseId,
                onLibraryTab = detail == null && !visibleEntryPresent && shell.selectedTab == TAB_LIBRARY,
            )
        }
    }
    LaunchedEffect(detail?.browseId) {
        if (shell.reorderTarget?.effectiveBrowseId() != detail?.browseId) shell.reorderTarget = null
    }
    SystemBarIcons(
        dark = !darkTheme && !shell.showNowPlaying && route != AppRoute.Replay &&
            shell.replayStory == null && !onboardingVisible,
    )
    AppHomeShelvesSyncEffect(viewModel)

    LaunchedEffect(updateNotice) {
        if (updateNotice != null && !shell.updateDialogShown) {
            shell.updateDialogShown = true
            shell.showUpdateDialog = true
        }
    }
    LaunchedEffect(localOnly) {
        if (localOnly) {
            if (shell.selectedTab == TAB_HOME) shell.selectedTab = TAB_LOCAL
            val currentSource = viewModel.searchSource.value
            if (currentSource != SearchSource.LIBRARY) {
                shell.preLocalOnlySearchSource = currentSource
                viewModel.setSearchSource(SearchSource.LIBRARY)
            }
        } else {
            shell.preLocalOnlySearchSource?.let { prev ->
                if (viewModel.searchSource.value == SearchSource.LIBRARY) viewModel.setSearchSource(prev)
                shell.preLocalOnlySearchSource = null
            }
        }
    }
    LaunchedEffect(localOnly, route) {
        if (localOnly && (route == AppRoute.Explore || route == AppRoute.Radio)) {
            navigator.pop()
        }
    }
    val incomingJamInvite by JamInviteLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incomingJamInvite) {
        val invite = incomingJamInvite ?: return@LaunchedEffect
        shell.activeJamInviteCode = invite.code
        shell.activeJamInviteServer = invite.serverUrl
        actions.dismissPlayer()
        shell.replayStory = null
        shell.showReplayShare = false
        shell.webSession = null
        navigator.reset(AppRoute.Settings, AppRoute.ListenTogether)
        JamInviteLink.handled()
    }
    LaunchedEffect(signedIn, shell.activeJamInviteCode) {
        if (signedIn && shell.activeJamInviteCode != null) {
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
        }
    }
    LaunchedEffect(viewModel) {
        LocalLibraryIndex.changes(context).collect { change ->
            LocalLibraryIndex.refreshIfConfigured(context, change.reason, change.uri)
        }
    }
    LocalDetailSyncEffects(
        topDetail = topDetail,
        savedDownloads = savedDownloads,
        savedCollections = savedCollections,
        offlinePlaylists = offlinePlaylists,
        localPlaylists = localPlaylists,
        webdavUrl = webdavUrl,
        viewModel = viewModel,
    )
    PlayerWindowEffects(
        showNowPlaying = shell.showNowPlaying,
        hasCurrentSong = player.song != null,
        nowPlayingLayout = nowPlayingLayout,
        hostActivity = hostActivity,
        showPlayerLayouts = shell.showPlayerLayoutsState,
        fullVideoMode = shell.fullVideoModeState,
        playerOrientationOverride = shell.playerOrientationOverrideState,
    )
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    LaunchedEffect(queueUndo) {
        shell.queueUndoNotice = queueUndo?.let { notice ->
            shell.queueNoticeId += 1
            QueueActionNotice(shell.queueNoticeId, notice.message)
        }
    }
    LaunchedEffect(shell.queueNotice?.id) {
        val shown = shell.queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (shell.queueNotice?.id == shown.id) shell.queueNotice = null
    }
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }
    AppLyricsLoaderEffect(
        song = player.song,
        durationMs = player.durationMs,
        viewModel = viewModel,
    )
    AppVersionSyncEffect(
        songVideoId = player.song?.videoId,
        shell = shell,
    )
    FullVideoModeEffect(
        fullVideoMode = shell.fullVideoModeState,
        fullVideoSearching = shell.fullVideoSearchingState,
        showNowPlaying = shell.showNowPlaying,
        appForeground = appForeground,
        controller = controller,
        switchingAudioVersion = shell.switchingAudioVersion,
        videoModeSong = player.song,
        queueIndex = player.queueIndex,
        convertedFromVideo = shell.convertedFromVideo,
        convertedAudioId = shell.convertedAudioId,
        versionContext = context,
        viewModel = viewModel,
        showQueueNotice = shell::showQueueNotice,
    )
    AppExternalLinkEffect(
        context = context,
        controller = controller,
        viewModel = viewModel,
        shell = shell,
        actions = actions,
        sharedLinkLabel = sharedLinkLabel,
        searchLabel = searchLabel,
        openedFileLabel = openedFileLabel,
    )
    LaunchedEffect(currentFeed) {
        if (currentFeed == MainViewModel.Feed.HOME) viewModel.onHomeShown()
        if (currentFeed == MainViewModel.Feed.LIBRARY) viewModel.onLibraryShown()
    }
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        open.add("local:all")
        shell.detailListStates.keys.retainAll(open)
        shell.localFolderStates.keys.retainAll(open)
    }
    val livePageKeys = navigator.entries.map { AppDestination.Route(it).key } +
        detailStack.map { AppDestination.Release(it.browseId).key }
    LaunchedEffect(livePageKeys) {
        val gone = shell.pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(shell.pageStates::removeState)
        shell.pageKeysSeen.removeAll(gone.toSet())
    }
    LaunchedEffect(shell.yearStoryOpen) {
        if (shell.yearStoryOpen) controller?.pause()
    }
}

@Composable
private fun AppHomeShelvesSyncEffect(viewModel: MainViewModel) {
    val homeState by viewModel.home.collectAsStateWithLifecycle()
    LaunchedEffect(homeState) {
        val shelves = (homeState as? UiState.Success)?.data.orEmpty()
        AppSettings.rememberHomeShelves(
            shelves.filter(HomeSections::isRecurring).associate { HomeSections.key(it) to it.title },
        )
    }
}
