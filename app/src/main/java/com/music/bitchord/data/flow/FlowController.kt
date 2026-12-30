package com.music.bitchord.data.flow

import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * StateFlow holder wiring [FlowStore] persistence and [FlowEngine] queue
 * building for [com.music.bitchord.ui.screens.FlowScreen].
 *
 * No DI container is used; this singleton owns the active Flow mix state and
 * cancels any superseded build when the user applies new mood/tuner settings
 * or requests a fresh mix.
 */
object FlowController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var buildJob: Job? = null

    private val _tracksState = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val tracksState: StateFlow<UiState<List<Song>>> = _tracksState.asStateFlow()

    val mood: StateFlow<FlowMood> get() = FlowStore.mood
    val tuner: StateFlow<FlowTuner> get() = FlowStore.tuner
    val bannedIds: StateFlow<Set<String>> get() = FlowStore.bannedIds

    private val _status = MutableStateFlow(
        FlowStatus(unlocked = false, favTrackCount = 0, favArtistCount = 0),
    )
    val status: StateFlow<FlowStatus> = _status.asStateFlow()

    private val _isGrowing = MutableStateFlow(false)
    val isGrowing: StateFlow<Boolean> = _isGrowing.asStateFlow()

    private val _rebuilding = MutableStateFlow(false)
    val rebuilding: StateFlow<Boolean> = _rebuilding.asStateFlow()

    /** Updates unlock status from the latest library/favorite counts. */
    fun updateStatus(favTrackCount: Int, favArtistCount: Int = 0) {
        _status.value = FlowStatus(
            unlocked = FlowRules.isUnlocked(favTrackCount, favArtistCount),
            favTrackCount = favTrackCount,
            favArtistCount = favArtistCount,
        )
    }

    /**
     * Loads the cached mix from [FlowStore] when fresh, or builds a new one
     * from [pool] via [FlowEngine].
     *
     * When [forceRebuild] is false and a fresh snapshot exists, it emits
     * immediately and only refreshes quietly if older than
     * [FlowStore.FLOW_AUTO_REFRESH_MS]. Failures never replace a working mix
     * and errors are never cached.
     */
    fun loadOrBuild(
        pool: FlowEngine.SeedPool,
        likeStatuses: Map<String, LikeStatus> = emptyMap(),
        genreOf: (String) -> List<String> = { emptyList() },
        forceRebuild: Boolean = false,
        favArtistCount: Int = _status.value.favArtistCount,
    ) {
        updateStatus(pool.favorites.size, favArtistCount)

        if (!forceRebuild) {
            val snapshot = FlowStore.readSnapshot()
            if (snapshot != null) {
                val (cached, builtAt) = snapshot
                val ageMs = System.currentTimeMillis() - builtAt
                val banned = FlowStore.bannedIds.value
                val filtered = cached.filterNot { it.videoId in banned }
                if (filtered.isNotEmpty() && ageMs < FlowStore.FLOW_TTL_MS) {
                    _tracksState.value = UiState.Success(filtered)
                    _isGrowing.value = false
                    _rebuilding.value = false
                    if (ageMs >= FlowStore.FLOW_AUTO_REFRESH_MS) {
                        launchBuild(
                            pool = pool,
                            likeStatuses = likeStatuses,
                            genreOf = genreOf,
                            silentRefresh = true,
                        )
                    }
                    return
                }
            }
        }

        launchBuild(
            pool = pool,
            likeStatuses = likeStatuses,
            genreOf = genreOf,
            silentRefresh = false,
        )
    }

    /**
     * Commits mood/tuner changes in [FlowStore] and rebuilds the mix once.
     */
    fun apply(
        mood: FlowMood,
        discovery: Float,
        memory: Float,
        excludedGenres: Set<String>,
        pool: FlowEngine.SeedPool,
        likeStatuses: Map<String, LikeStatus> = emptyMap(),
        genreOf: (String) -> List<String> = { emptyList() },
        favArtistCount: Int = _status.value.favArtistCount,
    ) {
        FlowStore.setMood(mood)
        FlowStore.setDiscovery(discovery)
        FlowStore.setMemory(memory)
        FlowStore.setExcludedGenres(excludedGenres)
        updateStatus(pool.favorites.size, favArtistCount)
        launchBuild(
            pool = pool,
            likeStatuses = likeStatuses,
            genreOf = genreOf,
            silentRefresh = false,
        )
    }

    /**
     * Permanently bans [song] from future Flow mixes and drops it from the
     * currently displayed list immediately.
     */
    fun ban(song: Song) {
        FlowStore.ban(song.videoId)
        val current = (_tracksState.value as? UiState.Success)?.data ?: return
        val next = current.filterNot { it.videoId == song.videoId }
        if (next.size != current.size) {
            _tracksState.value = UiState.Success(next)
            if (next.isNotEmpty()) FlowStore.saveSnapshot(next)
        }
    }

    /** Removes [videoId] from the ban list so it can appear in future mixes. */
    fun unban(videoId: String) {
        FlowStore.unban(videoId)
    }

    /** Records a user-initiated skip toward demotion/exclusion in [FlowEngine]. */
    fun recordSkip(videoId: String) {
        FlowStore.recordSkip(videoId)
    }

    private fun launchBuild(
        pool: FlowEngine.SeedPool,
        likeStatuses: Map<String, LikeStatus>,
        genreOf: (String) -> List<String>,
        silentRefresh: Boolean,
    ) {
        buildJob?.cancel()
        val hasExisting = (_tracksState.value as? UiState.Success)?.data?.isNotEmpty() == true
        if (!silentRefresh) {
            if (hasExisting) {
                _rebuilding.value = true
            } else {
                _tracksState.value = UiState.Loading
            }
        }

        val config = FlowStore.config
        val bannedAtStart = FlowStore.bannedIds.value
        val skipsAtStart = FlowStore.skipCounts.value

        buildJob = scope.launch {
            try {
                // Emit an immediate local mix before radio expansion when there is nothing on screen yet.
                if (!silentRefresh && !hasExisting) {
                    val favIds = pool.favorites.map { it.videoId }.toSet()
                    val eligibleLocal = (pool.favorites + pool.history + pool.quickPicks)
                        .distinctBy { it.videoId }
                        .filterNot {
                            FlowEngine.isExcluded(
                                candidate = it,
                                bannedIds = bannedAtStart,
                                likeStatuses = likeStatuses,
                                skipCounts = skipsAtStart,
                                tuner = config.tuner,
                                genreOf = genreOf,
                            )
                        }
                    if (eligibleLocal.isNotEmpty()) {
                        val preview = FlowEngine.tagFlow(
                            FlowEngine.orderLocalPool(
                                pool = eligibleLocal,
                                favIds = favIds,
                                history = pool.history,
                                skipCounts = skipsAtStart,
                                tuner = config.tuner,
                                mood = config.mood,
                                genreOf = genreOf,
                            ),
                        )
                        if (preview.isNotEmpty()) {
                            _tracksState.value = UiState.Success(preview)
                            _isGrowing.value = true
                        }
                    }
                } else {
                    _isGrowing.value = true
                }

                val built = FlowEngine.buildInitialQueue(
                    seeds = pool,
                    likeStatuses = likeStatuses,
                    bannedIds = bannedAtStart,
                    skipCounts = skipsAtStart,
                    config = config,
                    genreOf = genreOf,
                )
                val bannedNow = FlowStore.bannedIds.value
                val finalTracks = built.filterNot { it.videoId in bannedNow }

                if (finalTracks.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    _tracksState.value = UiState.Success(finalTracks)
                    FlowStore.saveSnapshot(finalTracks)
                } else if (!silentRefresh && (_tracksState.value !is UiState.Success)) {
                    currentCoroutineContext().ensureActive()
                    _tracksState.value = UiState.Success(emptyList())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!silentRefresh) {
                    val currentHasSongs = (_tracksState.value as? UiState.Success)?.data?.isNotEmpty() == true
                    if (!currentHasSongs) {
                        _tracksState.value = UiState.Error(e.message?.takeIf { it.isNotBlank() } ?: "Couldn't build your Flow mix")
                    }
                }
            } finally {
                val thisJob = currentCoroutineContext()[Job]
                if (buildJob === thisJob) {
                    _isGrowing.value = false
                    _rebuilding.value = false
                }
            }
        }
    }
}
