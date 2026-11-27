# References and Prior Art

## Build foundation

### CleverKeys (official)

- Repository: `https://github.com/tribixbite/CleverKeys`
- Pinned commit: `7732198e1da9b765567337af31ba901b18042b0e`
- License: **GPL-3.0**
- Relevant files:
  - `build-on-termux.sh`
  - `scripts/gradle-guard.sh`
  - `build.gradle`
  - `gradle.properties`
  - `settings.gradle`

Why it matters:

- proven native-Termux Kotlin/Compose/Gradle build;
- JDK 21 + `$HOME/android-sdk` + build-tools 34;
- aarch64 `aapt2` override;
- device-wide Gradle guard with no daemons;
- last local debug build: 8m51s incremental, 40 MB arm64 APK.

Do **not** copy the local `~/projects/cleverkeys` checkout: it is older (`a40ce7d…`) and has uncommitted changes. Use the pinned official commit.

`scripts/build-install.sh` in CleverKeys is only a convenience wrapper; it omits the aapt2 override. Use the `build-on-termux.sh` pattern as the primary entry.

## Prior task

### Earlier Termux launcher experiment

An unpublished launcher experiment (a Python/Kivy app wrapping a file
comparison) established the handoff facts this app relies on:

- `org.beeware.ARGV` accepts a JSON array of two file paths;
- such an app can preload both files but still needs one **Compare** tap;
- `am -S` cannot force-stop on this test device; `--activity-clear-task` works.

That was the first proof of the Termux-to-app handoff; Meldroid replaces it with
a native Compose shell.

## UX / feature references

### Diff Local — File Compare (Play Store)

- Package: `com.aprunner.filediff`
- URL: `https://play.google.com/store/apps/details?id=com.aprunner.filediff`
- Closed source, ads, telemetry per Play Data Safety (location, app info/performance, device IDs).

Useful feature set observed:

- Text / Files / Folders / Images modes;
- split and unified views;
- word-level highlighting;
- added/deleted counts and change navigation;
- line numbers, word wrap, "show inputs";
- folder tree with added/deleted/modified/identical;
- image before/after comparison;
- history, patch export.

Use as a **product/UX benchmark only**. Do not copy or decompile.

### Differ (sirmordred)

- URL: `https://github.com/sirmordred/Differ`
- License: **MIT**
- Android library for file/directory diff generation and HTML/WebView visualization, based on diff-to-html.
- Status: WIP, small project, no releases.

Useful as a reference or a possible WebView renderer. Do not depend on it without a spike.

### FolderCompare (abudnik)

- URL: `https://github.com/abudnik/FolderCompare`
- License: **GPL-3.0**
- Very old Eclipse/Java Android app; folder + file compare with `diff_match_patch`.
- Useful for folder-diff behavior and HTML report ideas; not for direct code reuse in a non-GPL app.

### DiffTool (reiryuki)

- URL: `https://github.com/reiryuki/DiffTool`
- Contains `classes.dex`, `resources.arsc`, APK artifacts, and APKPure links — **not source**.
- README describes it as a repackaged app by another author with permission changes.
- Do not use it as a code base; not relevant to this build.

### Twig

- URL: `https://github.com/dev2ex/twig`
- License: **GPL-3.0**
- Mature dual-pane Android file manager in Kotlin/XML views, with a `FileSystem`/`XFile` abstraction, directory compare, text compare with per-hunk merge arrows, image/hex compare, archives, network sources, terminal and git.
- Best treated as a **companion or possible host/fork**, not as a drop-in merge target: it is large, opinionated, GPL-3.0, and already has native compare. Meldroid’s unique contribution is the WebView Canvas and Termux/Dired workflow.

### Meld

- URL: `https://gitlab.gnome.org/GNOME/meld`
- License: GPL-2.0-or-later
- Python + GTK desktop application.

Meld is an excellent feature/UX reference. It is not a candidate for `build-on-termux.sh`: Android has no GTK/X11 runtime, and the build script is a Gradle Android builder, not a Linux app packager.

### Flutter-on-Termux article

- URL: `https://dev.to/gpmtube/creating-a-mobile-application-using-android-flutter-termux-android-studio-debian-vscode-11me`
- Not adopted. It is an installation-snippet article, stops before creating/building an APK, installs Android Studio inside Android, and relies on x86_64 Linux tooling that PRoot does not emulate on ARM64.

## Libraries to evaluate

| Library | License | Use |
| :--- | :--- | :--- |
| `java-diff-utils` | Apache-2.0 | line diff / opcodes |
| `diff-match-patch` | Apache-2.0 | word/character diff |
| AndroidX Compose | Apache-2.0 | UI |
| AndroidX Activity / Lifecycle | Apache-2.0 | app shell |
| `Differ` | MIT | reference; optional WebView renderer |

## License summary

- Adapted CleverKeys build/guard scripts: **GPL-3.0**, preserve attribution and license.
- Original app code: license to be chosen by the user.
- `java-diff-utils`, `diff-match-patch`, AndroidX: Apache-2.0.
- `Differ`: MIT.
- `FolderCompare`, Meld: GPL — reference only unless the app is GPL-compatible.
- Diff Local, DiffTool: no usable source license.
