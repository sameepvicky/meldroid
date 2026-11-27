# Meldroid Architecture

## 1. Product shape

Meldroid is an Android-only diff viewer, not a desktop Meld port.

Primary interaction:

1. Two files are supplied by SAF, a share intent, or a Termux launcher.
2. The app renders one aligned diff row list with two panes.
3. Each pane keeps a readable fixed minimum width; text does not wrap or shrink.
4. Vertical scrolling is shared; horizontal panning and pinch zoom operate on the diff canvas.
5. The user can jump between changes, switch split/unified view, and later compare folders.

## 2. First milestone

**Two-file side-by-side diff** with:

- aligned rows and blank filler rows,
- line numbers,
- added/deleted/changed backgrounds,
- intra-line word highlighting,
- independent horizontal pan per pane or one linked pan (decide in the UI spike),
- pinch zoom,
- change navigation,
- split and unified modes.

The first milestone does **not** include folder comparison, image comparison, three-way merge, VCS integration, or syntax highlighting.

## 3. Stack

| Layer | Choice |
| :--- | :--- |
| Language | Kotlin 2.0 |
| UI | Jetpack Compose + Material 3 |
| Build | Gradle + AGP 8.8.2 |
| SDK | compileSdk/targetSdk 34, minSdk 24 |
| JDK | 21 |
| Diff engine | Kotlin wrapper over `java-diff-utils` (Apache-2.0) initially |
| File access | Storage Access Framework + persisted tree permissions |
| Termux handoff | custom intent with two files, initially staged shared paths; optional loopback HTTP later |
| Build host | native Termux, adapted CleverKeys scripts |

Versions are starting points inherited from the working CleverKeys build. Raise them only after the build spike proves the baseline.

## 4. Project layout

Start with one application module to keep build time and configuration small. Keep pure diff code in a separate package with JVM unit tests; split it into a Gradle module only if the code grows.

```text
meld-android/
├── build.gradle
├── settings.gradle
├── gradlew
├── scripts/
│   ├── gradle-guard.sh          # adapted from CleverKeys
│   └── build-termux.sh          # adapted from build-on-termux.sh
└── app/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── kotlin/dev/mythings/meldroid/
        │   ├── MainActivity.kt
        │   ├── diff/            # pure diff model and algorithms
        │   ├── ui/              # Compose screens
        │   ├── files/           # SAF, URI and intent handling
        │   └── folder/          # later: folder scan and comparison
        └── res/
```

## 5. Diff model

The diff engine produces an aligned row list, not two independent file strings.

Each row has:

```text
leftLineNumber: Int?
rightLineNumber: Int?
leftText: String
rightText: String
kind: Equal | Added | Deleted | Changed
leftSegments / rightSegments: word-level highlight ranges
```

Algorithm:

1. Read bytes, detect binary, decode UTF-8 with BOM handling and a fallback.
2. Normalize line endings for comparison; preserve line-ending differences as an option later.
3. Split lines without wrapping.
4. Compute line opcodes with `java-diff-utils`. Its patch lists changed chunks only, so equal runs before, between, and after the chunks must be inserted explicitly from `delta.source.position` / `delta.target.position`.
5. Convert opcodes into aligned rows, inserting blank fillers on the missing side.
6. For `Changed` rows, optionally compute token/word-level ranges.
7. Run the diff off the UI thread; return an immutable result.

Required edge cases:

- empty files,
- no trailing newline,
- CRLF/LF,
- tabs,
- UTF-8 BOM,
- very long lines,
- Unicode/CJK,
- binary files,
- files with thousands of lines.

Large-file policy:

- reject or warn above a size/line threshold,
- disable intra-line diff above a lower line threshold,
- cap model memory,
- never block the main thread.

## 6. Compose diff canvas

Use one `LazyColumn` for vertical alignment. Each row contains:

- a fixed line-number gutter,
- left text,
- a divider,
- right text.

Horizontal pan and zoom (implemented first pass):

- store `leftPanX`, `rightPanX`, and a shared `zoom` in screen state;
- each pane has its own horizontal `draggable`, so both sides can be explored independently;
- vertical scrolling stays with the `LazyColumn`; the pinch handler is a parent `pointerInput` that consumes only two-pointer events;
- use `softWrap = false` and a content width larger than the viewport;
- translate text with `graphicsLayer` so panning does not recompose every row;
- recompute text size and row height from zoom for crisp text instead of only scaling a bitmap;
- clamp zoom to 0.7–2.5 and pan to the computed content width (capped at 20,000 dp for pathological lines).

Do not replace the custom pinch handler with `transformable` without testing vertical scrolling: `transformable` consumes one-finger drags and prevents the list from scrolling.

If Compose text performance is insufficient on large files, the fallback is a WebView diff canvas with Compose chrome. Do not switch until measured.

### Display modes

`Canvas` is the default. The diff is rendered as one HTML page inside an Android `WebView`, with both panes, line numbers, the divider, and backgrounds in a single scroll/zoom surface. The page uses fixed 120-column panes and is built once per comparison. WebView owns horizontal/vertical scrolling, pinch zoom, and text selection; the Compose shell owns the toolbar, mode switch, stats, file access, and folder views.

The approach follows the WebView route used by mature mobile diff viewers: the page is loaded as `data:text/html` with `setInitialScale` and a zoom factor, so the platform owns scrolling, zoom and text selection. Compose text relayout was measurably slower and had no native text selection.

Wrap width is adjustable 40–120 columns in 10-column steps. The initial value is the 90th percentile of non-empty line lengths, rounded to 10 and clamped. Canvas HTML and Overview both use the same value.

The Compose shell also owns merge controls. `MergeEngine` applies the active block from the aligned rows, re-diffs, and keeps an undo stack. Save writes with All files access or a writable provider. For Termux-private paths, the launch wrapper writes a staged→original manifest and `meldroid-sync.sh` copies saved staged files back to the original paths.

Toolbar visibility is stored in `meldroid.toolbar` preferences; Reload is hidden by default and Reset is visible.

`Overview` uses the same wrapping and tiny layout, but the gutters stay fixed while only the code text pans.

`Reading` is the previous side-by-side view: no wrapping, 1.35 line height, 100% default zoom, and independent horizontal pan per pane. A top-bar button cycles Canvas → Overview → Reading; changing mode or file pair resets zoom, pan, and scroll.

`docs/implementation-plan.md` still has the phase list; the mode work belongs to Phase 2 polish.

## 7. File access and Termux handoff

### In-app pickers

Use SAF:

- `ACTION_OPEN_DOCUMENT` for two files,
- `ACTION_OPEN_DOCUMENT_TREE` for folder comparison,
- persist URI permissions,
- never request broad storage access for the normal path.

### Termux launcher

The app should accept an explicit intent:

```text
action: dev.mythings.meldroid.action.COMPARE
extras: left, right, left_label, right_label
```

`MainActivity` should be `singleTask` and handle `onNewIntent` so a second launch updates the current screen.

For the first integration, use the staging pattern:

- the Termux wrapper stages two files under a shared folder,
- the app receives the two paths,
- the app starts with those files already loaded.

If private Termux files must be compared without copying, add a loopback HTTP bridge later. That is the secure long-term path, but it is not needed to prove the first UI.

### Folder comparison

Folder mode uses SAF trees. Scan metadata and content hashes off the main thread. Classify:

```text
identical / modified / added / deleted
```

A content hash is required; size + timestamp is not enough.

Current first pass:

- two SAF tree pickers;
- recursive `DocumentFile` walk collecting relative paths;
- size check first, then SHA-256 only when sizes match;
- flat list grouped by directory, changed-only by default;
- modified, added, and deleted rows open the split diff (a missing side renders as empty);
- expandable trees and metadata-only filters are deferred.

## 8. Build and packaging

Build foundation:

- official CleverKeys commit `7732198e1da9b765567337af31ba901b18042b0e`,
- `build-on-termux.sh` adapted to this project,
- `scripts/gradle-guard.sh` adapted with a new lock/log name,
- Termux `aapt2` override:
  `-Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2`,
- JDK 21, `$HOME/android-sdk`, build-tools 34.0.0.

Do not copy the dirty local CleverKeys checkout. Do not use `scripts/build-install.sh` as the primary build entry because it omits the aapt2 override.

Debug package:

- separate `applicationId` suffix (`.debug`),
- `adb install -r`, never `adb uninstall` for the normal loop,
- `termux-open` fallback.

## 9. Licensing

- CleverKeys build/guard scripts: **GPL-3.0**; adapted scripts remain GPL-3.0.
- App source: original unless a compatible library is used.
- `java-diff-utils`: Apache-2.0.
- `Differ`: MIT, WIP reference.
- `FolderCompare`: GPL-3.0 reference only; do not copy into a non-GPL app.
- Meld: GPL-2.0-or-later; UX reference only, not a port.
- Diff Local: proprietary; no source.
- DiffTool repository: repackaged APK artifacts, not source; do not use.

## 10. Open decisions

- Working app name/package (`Meldroid` / `dev.mythings.meldroid` are placeholders).
- Independent pan per pane vs linked pan: per-pane pan allows exploring each side, linked pan is easier for aligned reading.
- Compose diff canvas vs WebView fallback after the performance spike.
- Folder tree UI: flat list with path indentation or a real expandable tree.
- Whether to support image comparison in the first public milestone.
