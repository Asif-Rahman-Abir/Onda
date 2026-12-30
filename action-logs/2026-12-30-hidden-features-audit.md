# Action Log: 2026-12-30 — Hidden Features Audit & Enablement

## Request
Use a swarm of agents to find features that are not displayed in the app, make them visible, make sure all features are working, keep logs of every action in `action-logs/`, and include this instruction in `AGENTS.md`.

## Timeline

### 2026-12-30 16:20 +06:00 — coordinator
- Checked repo state: branch `main` tracking `origin/main`.
- Loaded `swarm_pane` and `tiered-subagent-workflow` skills.
- Titled swarm: `Audit & Enable Hidden App Features`.
- Created `action-logs/README.md` and this log file.
- Updated `AGENTS.md` to add the **Action Logs (`action-logs/`)** rule under Working Rules.
- Next: Launch read-only audit swarm across Settings/Flags, Navigation/Screens/Dialogs, Player/Lyrics/Audio/Replay, and TV/WearOS/Widgets/Backends to locate all hidden, disabled, gated, or unwired features.

### 2026-12-30 16:22 +06:00 — coordinator
- Launched 4 read-only audit swarm workers (`inherit` workspace):
  - `flags-settings` (`879a70e3-00ae-4883-94dc-c71c552ec609`)
  - `screens-nav` (`a0a0c92a-faea-448b-9b7b-9861a6bfd1ea`)
  - `player-audio` (`ce859bb0-3b1d-44bb-88e1-3bd83b6e026c`)
  - `platform-extras` (`dc57a8e8-644c-4f91-b0b7-d6ebafe1436b`)
- Wrote swarm plan file at `<appDataDir>/brain/4bea38ff-bd69-41db-b297-e8296a64b60a/.system_generated/swarm/plan.json`.
- Waiting for audit workers to post findings to the swarm board.

### 2026-12-30 16:25 +06:00 — Audit Swarm Findings Consolidated
All 4 read-only audit workers completed:
- **#5 `platform-extras`**:
  - **Flow** (`FlowModels.kt`, `FlowEngine.kt`, `FlowStore.kt`, `FlowScreen.kt`, `FlowSaveDialog`): built but stubbed/unwired in `AppPageHost.kt:420-452` with no nav entry.
  - **TV Discord Rich Presence** (`TvDialogs.kt:1153`, `TvSettingsScreen.kt:78-79`): commented out.
  - **TV Deep Links** (`TvActivity.kt:64-66`, `tv/src/main/AndroidManifest.xml:276-299`): consumed, not observed in `TvApp.kt`.
  - **TV Equalizer** (`TvEqualizerDialog.kt:83-120`): missing Dynamic Tone, Preamp, Auto-Preamp, Custom Presets, Balance.
  - **TV Scrobbling** (`TvDialogs.kt:1185-1205`): read-only disabled row.
  - **TV Manifest**: registers phone widgets (`MediaWidgetSquare/Wide/Pill`).
  - **Wear OS Installer**: gated on `WatchInstaller.available(context)` (`-Pbitchord.bundleWear=false` hides it on dev emulator APKs).
- **#6 `flags-settings`**:
  - **JioSaavn source** (`SourceRegistry.kt:40,128-170`, `SourcesScreen.kt:226`, `SettingsSheet.kt:782-808`): filtered out of Sources list, search-only in Settings, force-disabled by `KEY_JIOSAAVN_HIDDEN_V2`.
  - **`customAccentColor`** (`AppSettings.kt:792`): persisted, zero UI, zero theme reader.
  - **`usbAllowFixedVolume`** (`AppSettings.kt:517`): persisted, zero UI, zero reader.
  - **`showListenTogetherButton`** (`AppSettings.kt:671`, `AndroidPlayerHost.kt:160`, `PlayerHost.kt:337`): persisted & bridged to `PlayerHost`, zero Settings toggle & zero reader in `NowPlayingScreen`.
  - **Last.fm scrobbling**: stale search keyword `"last.fm"` (`SettingsSheet.kt:449`) and strings mentioning Last.fm (`strings.xml:737-738`).
  - Intentionally gated: `LyricsSource.MEGALOBIZ`, `STATS_API_URL`, `DEBUG` logs, `localOnly` mode, `watchAvailable`, `fullBleedArtworkAvailable`.
- **#7 `player-audio`**:
  - **Flow** + `FlowStore`: confirmed unwired/stubbed.
  - **Podcasts & Audiobooks** (`PodcastsScreen.kt:39`, `PodcastCatalog.kt:14`, `AppPageHost.kt:454-456`): unreachable route, no-op click handlers.
  - **`ACTION_TUNE_RADIO` / `tuneRadioTo`** (`PlaybackCommands.kt:14`, `LibraryCallback.kt:207`, `PlayerConnection.kt:166`): exported, unhandled, uncalled.
  - **`ACTION_SWAP_TO_VERSION`**: dead legacy command superseded by `ACTION_SWAP_VERSION`.
  - **Duplicate ListenBrainz dialog** (`SettingsSheet.kt:360`, `SettingsGeneralSections.kt:1645,1892`): dead state (`showListenBrainzTokenDialog` never set true).
- **#8 `screens-nav`**:
  - Confirmed **Podcasts** & **Flow** (`FlowSaveDialog` 0 callers).
  - **`LyricsSidePanel` & `QueueSidePanel`** (`PlayerSidePanels.kt:39,139`): 0 external callers.
  - Dead/superseded: `AccountChannelDialog.kt:62`, `ServerHealthRow` (`ListenTogetherScreen.kt:599`), `PartyAvatar` (`ListenTogetherScreen.kt:1002`), `rememberMyAvatar` (`ListenTogetherSheets.kt:732`), `TrailingGlyph` (`LocalFolderCards.kt:625`), `playerPlayPausePressCircle` (`PlayerPlayPauseMotion.kt:219`).
  - Commented out: `FrostedTopBar.kt:223` scrolling center title, `HomeScreen.kt:752` `HomeTitle`.
  - Intentional seasonal gate: `ReplayYear` (Dec 1–31 only).

### 2026-12-30 16:33 +06:00 — coordinator
- User instructed: continue where you left off with the swarm.
- Planned parallel implementation swarm with strictly disjoint file ownership:
  1. `flow-wirer`: Build `FlowController` wrapping `FlowStore` + `FlowEngine` + `FlowSaveDialog` integration; wire `FlowStore.init(this)` in `BitChordApplication.kt`.
  2. `podcasts-wirer`: Complete `PodcastCatalog.kt` (RSS episode & LibriVox audio file loading) and `PodcastsScreen.kt` (tappable items, episodes/chapters sheet, error/empty states, playback callback).
  3. `sources-party-wirer`: Surface JioSaavn in `SourcesScreen.kt` (preserving mismatch confirmation dialog) and wire `ServerHealthRow` in `ListenTogetherScreen.kt`.
  4. `tv-wirer`: Re-enable `TvDiscordDialog` in `TvSettingsScreen.kt` and inspect/wire `PlayerDeepLink` & `MusicLink` observation in `TvApp.kt`.
- Coordinator will integrate `AppPageHost.kt` and navigation entry points (Home/Explore) once workers report back, avoiding any concurrent edits to `AppPageHost.kt`.

### 2026-12-30 16:34 +06:00 — `tv-wirer` (#13) + coordinator
- `tv/src/main/java/com/music/bitchord/ui/tv/screens/TvSettingsScreen.kt`: Restored `Discord` in `SettingsSheet`, added row under Connections, mounted `TvDiscordDialog`.
- `tv/src/main/java/com/music/bitchord/ui/tv/TvApp.kt`: Wired `PlayerDeepLink.pending` and `MusicLink.pending` (Track, Page, Search, Resume, LocalFile).
- `tv/src/main/java/com/music/bitchord/TvActivity.kt`: Added `consumeLinks(intent)` on cold launch (`savedInstanceState == null`) so deep links work on startup too.

### 2026-12-30 16:34 +06:00 — `flow-wirer` (#14) & `sources-party-wirer` (#15)
- `flow-wirer`:
  - Created `app/src/main/java/com/music/bitchord/data/flow/FlowController.kt` (full `StateFlow` controller backed by `FlowStore` + `FlowEngine`).
  - Added `FlowStore.init(this)` in `app/src/main/java/com/music/bitchord/BitChordApplication.kt`.
- `sources-party-wirer`:
  - `app/src/main/java/com/music/bitchord/ui/screens/SourcesScreen.kt:226`: Removed `|| it.kind == SourceKind.JIOSAAVN` so JioSaavn appears in the fixed sources list (default off, existing mismatch confirmation dialog on enable).
  - `app/src/main/java/com/music/bitchord/ui/screens/ListenTogetherScreen.kt:152,482-485`: Collected `ListenTogether.serverStatus` and rendered `ServerHealthRow` with `ListenTogether.refreshServerHealth(showChecking = true)`.

### 2026-12-30 16:36 +06:00 — `podcasts-wirer` (#16) & coordinator integration
- `podcasts-wirer`:
  - `app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt`: Added safe `runCatching` handling, `fetchPodcastEpisodes(feedUrl, limit)` (XmlPullParser RSS parser), and `fetchAudiobookChapters(identifier)` (Internet Archive metadata JSON).
  - `app/src/main/java/com/music/bitchord/ui/screens/PodcastsScreen.kt`: Added clickable rows with artwork, IME Search, empty/error+Retry states, M3 `ModalBottomSheet` episode/chapter browser, and `onPlayEpisode` callback.
- coordinator integration:
  - `sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/HomeScreen.kt`: Added optional `flowTitle`/`onFlowClick` and `podcastsTitle`/`onPodcastsClick` rows inside `HomeShortcutsBlock`.
  - `app/src/main/java/com/music/bitchord/ui/app/AppPageHost.kt`:
    - Wired `AppRoute.Flow` to `FlowController`, `FlowScreen`, `FlowSaveDialog`, `MainViewModel` seeds (`library.likedSongs`, `history`, `home` quick picks, `likeStatuses`), `ArtistFacts.genresFor`, playback, and `createPlaylistWithVideoIds`.
    - Wired `AppRoute.Podcasts` with `onPlayEpisode` playing direct HTTP episode/chapter URLs via `Song(localUri = audioUrl)`.
    - Passed Flow and Podcasts shortcut callbacks into `HomeScreen`.
- Next: Compile `:app:compileDevDebugKotlin` and `:tv:compileDevDebugKotlin` via `gradle-ci-scout` (`flash_lite`).

### 2026-12-30 16:38 +06:00 — Verification & Static Review
- **Gradle compile blocker (`gradle-ci-scout`):** `JAVA_HOME` is not set and no `java`/`javac`/Android SDK is installed in this Linux container, so `:app:compileDevDebugKotlin`, `:tv:compileDevDebugKotlin`, unit tests, and emulator verification could not be executed here.
- **Static review performed on full `git diff`:**
  - Verified all imports, parameter names, and signatures across `AppPageHost.kt`, `HomeScreen.kt`, `FlowController.kt`, `BitChordApplication.kt`, `SourcesScreen.kt`, `ListenTogetherScreen.kt`, `TvActivity.kt`, `TvApp.kt`, and `TvSettingsScreen.kt`.
  - Confirmed `YtMusicRepository.trackLinks(String): Result<Song>`, `PlaylistPrivacy.PRIVATE`, `MainViewModel.searchFor(String)`, `AppShellState.openSongMenu(Song)`, `Downloads.isMissingLocalFile` (returns `false` for `http`/`https`), and `FlowController` state/concurrency guards.
- **Remaining / Not done in this session:**
  - Run `./gradlew :shared:jvmTest :sharedUi:jvmTest :app:compileDevDebugKotlin :tv:compileDevDebugKotlin --console=plain --quiet` and emulator 3-way verification on a machine with JDK + Android SDK.
  - Remaining audit items left untouched (by design / cleanup candidates): orphaned `AppSettings` (`customAccentColor`, `usbAllowFixedVolume`, `showListenTogetherButton`), `LyricsSidePanel`/`QueueSidePanel` (`PlayerSidePanels.kt`), dead `ACTION_TUNE_RADIO`/`ACTION_SWAP_TO_VERSION`, duplicate `showListenBrainzTokenDialog`, stale `"last.fm"` search keyword/copy, `AccountChannelDialog`, `PartyAvatar`, `rememberMyAvatar`, `TrailingGlyph`, `playerPlayPausePressCircle`, TV Equalizer parity, and TV Scrobbling.

### 2026-12-30 16:40 +06:00 — Gradle retry update (`gradle-ci-scout`)
- Build attempted with Java `25.0.5.1`, which failed with `java.lang.IllegalArgumentException: 25.0.5.1` (Kotlin/Gradle version in this repo requires JDK 17 or 21).
- No JDK 17/21 was found in the default sandbox paths (`/home/asifrahmanabir/.jdks`, `/usr/lib/jvm`, `/opt/java`).

### 2026-12-30 16:57 +06:00 — coordinator (GitHub Actions Mobile + TV Release)
- Updated `.github/workflows/auto-release-apk.yml` to build both `:app:assembleProdRelease` and `:tv:assembleProdRelease` on JDK 17 with NDK `27.0.12077973` and C++ caches.
- Triggers automatically on `release` (`published`), `push` tags (`v*`), and `workflow_dispatch`.
- Configures release signing automatically when `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, and `RELEASE_KEY_ALIAS` secrets exist (verifying both mobile and TV APKs with `apksigner`), and falls back to clearly named `-unsigned.apk` assets if secrets are missing.
- Generates `SHA256SUMS.txt`, uploads all assets as workflow artifacts, and publishes/attaches them automatically to the GitHub Release via `softprops/action-gh-release@v2`.

### 2026-12-30 18:01 +06:00 — Fix `:app:compileDevDebugUnitTestKotlin` failure
- CI passed `:shared:jvmTest`, `:sharedUi:jvmTest`, `:app:compileDevDebugKotlin`, `:tv:compileDevDebugKotlin`, and `:tv:testDevDebugUnitTest`.
- Only failure: `app/src/test/java/com/music/bitchord/data/podcasts/PodcastCatalogTest.kt` imported `kotlin.test.{assertEquals, assertFailsWith, assertTrue}`, which is not on `:app`'s test classpath (uses JUnit 4 `org.junit.Assert.*`).
- Replaced with `org.junit.Assert.{assertEquals, assertThrows, assertTrue}` and updated `assertFailsWith<T>` to `assertThrows(T::class.java)`.
