# Release, Flow, Podcast, and TV Review Fixes

## Findings checked

Verified the supplied findings against the current release workflow, Flow controller and route, podcast catalog, Home route, and TV screens/components. All findings remained applicable.

## Changes

- Added a filename-safe release-tag value for mobile/TV APK destinations and the uploaded artifact name, while retaining the original tag for release metadata.
- Passed release tags through environment variables, retained existing prerelease status for non-release runs, rejected existing tags that point to another build commit, and set `target_commitish` to the build SHA.
- Clarified that pre-approval read-only inspections and findings are exempt from Action Logs.
- Preserved pending forced Flow builds across seed updates, applied current dislike exclusions to displayed and in-flight results, and filtered the previous mix after an empty rebuild.
- Requested history before Flow builds its seed pool and forced a rebuild when the history input changes. Gated the Home Flow shortcut using current favorite-track and favorite-artist counts.
- Grouped Archive derivatives with their `original` recording and added a focused catalog test.
- Made the TV detail effect respond to a missing page, added a token-only save action, and masked Discord tokens while preserving the default text-field behavior.

## Validation

- `git diff --check` passed.
- `bash -n` passed for the release metadata and tag-commit check scripts extracted from the workflow.
- The Gradle build/test command could not run: `JAVA_HOME` and `java` are unavailable. The Gradle helper agent could not start because its requested model is unsupported.
- Emulator verification could not run because `adb` is unavailable. The UI layout reviewer could not start because its requested model is unsupported; UI layout and focus were reviewed directly.
