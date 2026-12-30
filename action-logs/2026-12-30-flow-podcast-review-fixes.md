# Flow and Podcast Review Fixes

Timestamp: 2026-12-30 17:12:46 +0600
Agent: Copilot SDK assistant

## Scope

Addressed the supplied Flow mix, podcast catalog, podcast detail loading, saved-mix state, favorite-artist unlock count, and TV deep-link focus findings. Existing unrelated edits in `.github/workflows/auto-release-apk.yml` and `action-logs/2026-12-30-hidden-features-audit.md` were preserved.

## Changes

- Made Flow build jobs lazy before publishing their identity and serialized state/ban publication in [FlowController.kt](../app/src/main/java/com/music/bitchord/data/flow/FlowController.kt#L30) and [launchBuild](../app/src/main/java/com/music/bitchord/data/flow/FlowController.kt#L190). Restored snapshots now use `FlowEngine.isExcluded` with current bans, skips, and tuner exclusions at [FlowController.kt](../app/src/main/java/com/music/bitchord/data/flow/FlowController.kt#L79).
- Updated podcast HTTP/XML handling and parser error propagation at [PodcastCatalog.kt](../app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt#L36), namespace-aware RSS parsing at [PodcastCatalog.kt](../app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt#L127), duration validation at [PodcastCatalog.kt](../app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt#L263), Archive endpoint construction at [PodcastCatalog.kt](../app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt#L24), and alternate-encoding selection at [PodcastCatalog.kt](../app/src/main/java/com/music/bitchord/data/podcasts/PodcastCatalog.kt#L337).
- Added an artist count to the library model at [Models.kt](../shared/src/commonMain/kotlin/com/music/bitchord/data/model/Models.kt#L691) and wired it through Flow; saved state now compares saved IDs to displayed IDs at [AppPageHost.kt](../app/src/main/java/com/music/bitchord/ui/app/AppPageHost.kt#L436).
- Guarded podcast detail results and loading cleanup by request identity at [PodcastsScreen.kt](../app/src/main/java/com/music/bitchord/ui/screens/PodcastsScreen.kt#L144).
- Routed TV player deep links through the existing focus-capturing open path at [TvApp.kt](../tv/src/main/java/com/music/bitchord/ui/tv/TvApp.kt#L320).
- Added focused tests in [PodcastCatalogTest.kt](../app/src/test/java/com/music/bitchord/data/podcasts/PodcastCatalogTest.kt) and [FlowLibraryCountTest.kt](../shared/src/jvmTest/kotlin/com/music/bitchord/data/flow/FlowLibraryCountTest.kt).

## Review and Verification

- Reviewed the current source and callers; `git diff --check` passed.
- The graph index command was unavailable (`graphify-local` not found).
- The configured Neon CLI rejected the required effort option, and the UI reviewer agent could not start because its model was unsupported. Per workflow, a direct source self-audit was used instead; neither external review completed.
- The Gradle runner agent could not start because its model was unsupported. Direct Gradle verification was attempted, but the environment has neither `JAVA_HOME` nor a `java` executable. The new tests and builds therefore remain unverified.
