# Meldroid

A phone-first, side-by-side **diff viewer for Android**, in the spirit of
[Meld](https://meldmerge.org/): every pane keeps a readable minimum width and
you pan or zoom the diff canvas instead of shrinking or wrapping the code.

Meldroid is not a desktop Meld port. It is built for the way files actually
reach a phone: a share sheet, a file picker, a Termux/Dired launch, or an
`adb` command.

## Status

`0.1.0` — this works for its author's daily use and is **not actively
developed further**. Two-file comparison, Canvas/Overview/Reading views,
per-block merge with undo, folder comparison and the Termux handoff all build
and run on-device. Issues and pull requests may go unanswered: the code is
published because it works, not because a roadmap is open. Three-way merge, VCS
integration and syntax highlighting are out of scope.

## Features

- **Canvas** (default): both files in one wide rendering so the divider pans
  with the text; whole-canvas pinch zoom and pan.
- **Overview**: same map with fixed line-number gutters.
- **Reading**: ordinary side-by-side text with an independent pan per pane.
- Aligned rows, line numbers, added/deleted/changed row backgrounds and
  word-level highlighting inside changed lines.
- Change navigation (`Prev`/`Next`), added/deleted summary, and a `✓ identical`
  state when the files match.
- Per-block merge `L → R` / `R → L` with Undo, Reset, Reload and Save for
  writable pairs.
- Adjustable 40–120 column wrapping, selectable compact (`~`, `INT`, `SD`) or
  full paths, and a customisable toolbar that persists.
- Folder comparison by content hash: added / deleted / modified / identical.
- System-following light/dark status and navigation bars.
- Handoff from Termux: `COMPARE` intent for two files or two folders, plus a
  sync-back watcher for files staged in Termux-private storage.
- Share-sheet intake (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) from any app.

## Requirements

- Android 7.0 (API 24) or newer.
- To build: JDK 17+ and the Android SDK (compile SDK 34, build-tools 34).
- Building on the phone itself needs Termux with the Android SDK under
  `$HOME/android-sdk` and JDK 21.

## Build

On a desktop checkout, the usual Gradle tasks work:

```sh
./gradlew :app:assembleDebug
```

On Termux (ARM64), use the guarded script — it sets up `JAVA_HOME`, the SDK,
the Termux-native `aapt2` override, and runs Gradle through a device-wide
singleton so a build never competes with itself:

```sh
scripts/build-termux.sh debug --no-install
```

`scripts/build-termux.sh --help` lists every flag (`--clean`, `--low-mem`,
`--slow`, install via `adb`, and release-signing environment variables).

## Usage

- **From a file manager**: open two files with Meldroid (share sheet, or the
  Termux launcher below).
- **From Termux**:
  ```sh
  scripts/open-with-meldroid.sh left.kt right.kt
  scripts/open-with-meldroid.sh dirA/ dirB/     # folder comparison
  ```
- **`adb`**:
  ```sh
  adb shell am start -n dev.mythings.meldroid/.MainActivity \
    --es left /sdcard/Download/left.kt --es right /sdcard/Download/right.kt
  ```

Direct access to shared storage needs the one-time **All files access** grant.
Without it, the manual storage pickers still work.

## Repository layout

```text
app/src/main/kotlin/dev/mythings/meldroid/   app, diff engine, folder scan, UI
app/src/test/kotlin/…                        JUnit tests for the diff/merge core
app/src/main/res/                            manifest, theme, strings
scripts/                                     Termux build, launch, sync helpers
docs/architecture.md                         structure and technical choices
docs/references.md                           prior art, licenses and attribution
```

## Docs

- `docs/architecture.md` — how the Canvas/Overview/Reading views and the diff
  engine fit together.
- `docs/references.md` — the projects this was built on and their licenses.

## License and attribution

Meldroid is free software, licensed under the **GNU General Public License,
version 3 or later** (GPL-3.0-or-later). See `LICENSE`.

The Termux build/guard scripts are adapted from
[CleverKeys](https://github.com/tribixbite/CleverKeys) (GPL-3.0, pinned commit
`7732198`), and keep that license and attribution. See `docs/references.md`.
