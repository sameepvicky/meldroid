#!/usr/bin/env bash
# Open two files or two directories in Meldroid from Termux, Dired or Yazi.
#
# Shared-storage paths are passed directly. Termux-private paths are copied
# under Documents/termux-tmp/meldroid first. Meldroid needs Android's
# "All files access" permission to read those absolute paths; the app shows a
# one-time grant button. No SAF tree is involved.

set -u
export PATH="/data/data/com.termux/files/usr/bin:$PATH"

ACTION="dev.mythings.meldroid.action.COMPARE"
APP_ACTIVITY="dev.mythings.meldroid.MainActivity"
APP_PACKAGE="${MELDROID_PACKAGE:-dev.mythings.meldroid.debug}"
SHARED_ROOT="/storage/emulated/0"
STAGE_ROOT="$SHARED_ROOT/Documents/termux-tmp/meldroid"
CACHE_DIR="${XDG_CACHE_HOME:-$HOME/.cache}/meldroid"
LOG="$CACHE_DIR/last-launch.log"

notify() {
    if command -v termux-toast >/dev/null 2>&1; then
        termux-toast "$*" >/dev/null 2>&1 || true
    fi
}

die() {
    printf 'meldroid: %s\n' "$*" >&2
    notify "Meldroid: $*"
    exit 1
}

if [ "$#" -ne 2 ]; then
    die "select exactly two files or two directories (got $#)"
fi

command -v am >/dev/null 2>&1 || die "the Android am command was not found"

PM_BIN="${PM_BIN:-/data/data/com.termux/files/usr/bin/pm}"
if [ ! -x "$PM_BIN" ]; then
    PM_BIN=$(command -v pm 2>/dev/null || true)
fi
if [ -n "$PM_BIN" ] && [ -x "$PM_BIN" ]; then
    if ! "$PM_BIN" path "$APP_PACKAGE" 2>/dev/null | grep -q '^package:'; then
        if "$PM_BIN" path dev.mythings.meldroid 2>/dev/null | grep -q '^package:'; then
            APP_PACKAGE=dev.mythings.meldroid
        fi
    fi
fi

resolve_path() {
    local path="$1"
    [ -e "$path" ] || die "not found: $path"
    path=$(realpath -- "$path" 2>/dev/null) || die "cannot resolve: $path"
    printf '%s\n' "$path"
}

sync_sig() {
    stat -c '%s:%Y' -- "$1" 2>/dev/null
}

# Rewrite one manifest line with a new baseline signature, leaving other lines
# (including old two-field ones) untouched.
update_baseline() { # manifest staged newsig
    local manifest="$1" staged="$2" newsig="$3" tmp
    tmp="$manifest.tmp.$$"
    if awk -F'\t' -v OFS='\t' -v s="$staged" -v n="$newsig" \
        '$1 == s { print $1, $2, n; next } { print }' \
        "$manifest" >"$tmp" 2>/dev/null; then
        mv -f -- "$tmp" "$manifest" 2>/dev/null || rm -f -- "$tmp"
    else
        rm -f -- "$tmp"
    fi
}

# Copy back only what the app saved. A staged file counts as saved when its
# size:mtime differs from the baseline written at staging time. Comparing the
# staged file with the original is NOT enough: the original may simply have
# been edited after staging, and that comparison used to revert whole trees
# (see the 2026-11-27 Meldroid source loss).
sync_previous_manifests() {
    local manifest staged original baseline current
    for manifest in "$STAGE_ROOT"/*/sync.tsv; do
        [ -f "$manifest" ] || continue
        while IFS=$'\t' read -r staged original baseline; do
            [ -n "$staged" ] || continue
            [ -f "$staged" ] || continue
            [ -f "$original" ] || continue
            if [ -z "$baseline" ]; then
                printf '[%s] skipped (no baseline): %s\n' \
                    "$(date '+%Y-%m-%d %H:%M:%S')" "$staged" >> "$LOG"
                continue
            fi
            current=$(sync_sig "$staged") || continue
            [ "$current" = "$baseline" ] && continue
            mkdir -p -- "$(dirname -- "$original")" 2>/dev/null || true
            if cp -f -- "$staged" "$original" 2>/dev/null; then
                printf '[%s] recovered %s -> %s\n' \
                    "$(date '+%Y-%m-%d %H:%M:%S')" "$staged" "$original" >> "$LOG"
                update_baseline "$manifest" "$staged" "$current"
            fi
        done < "$manifest"
    done
}

sync_previous_manifests

LEFT=$(resolve_path "$1")
RIGHT=$(resolve_path "$2")
[ "$LEFT" != "$RIGHT" ] || die "choose two different items"

LEFT_IS_DIR=0
RIGHT_IS_DIR=0
[ -d "$LEFT" ] && LEFT_IS_DIR=1
[ -d "$RIGHT" ] && RIGHT_IS_DIR=1
[ -f "$LEFT" ] || [ "$LEFT_IS_DIR" -eq 1 ] || die "not a file or directory: $LEFT"
[ -f "$RIGHT" ] || [ "$RIGHT_IS_DIR" -eq 1 ] || die "not a file or directory: $RIGHT"
[ "$LEFT_IS_DIR" -eq "$RIGHT_IS_DIR" ] || die "choose either two files or two directories"

if [ "$LEFT_IS_DIR" -eq 1 ]; then
    MODE="folders"
else
    MODE="files"
fi

SESSION_DIR="$STAGE_ROOT/$(date +%Y%m%d-%H%M%S)-$$"
SYNC_MANIFEST="$SESSION_DIR/sync.tsv"

record_sync() {
    local sig
    mkdir -p -- "$SESSION_DIR" 2>/dev/null || true
    sig=$(sync_sig "$1")
    printf '%s\t%s\t%s\n' "$1" "$2" "${sig:-}" >> "$SYNC_MANIFEST"
}

stage_one() {
    local index="$1"
    local source="$2"

    case "$source" in
        "$SHARED_ROOT"/*)
            printf '%s\n' "$source"
            return 0
            ;;
    esac

    local digest base destination
    digest=$(printf '%s' "$source" | sha256sum | cut -c1-12)
    base=$(basename -- "$source")
    destination="$SESSION_DIR/$index-$digest/$base"
    mkdir -p -- "$(dirname -- "$destination")" || die "cannot create staging directory"

    if [ -d "$source" ]; then
        mkdir -p -- "$destination" || die "cannot stage directory: $source"
        cp -R -- "$source"/. "$destination"/ || die "cannot copy directory: $source"
        while IFS= read -r -d '' file; do
            relative="${file#"$source"/}"
            record_sync "$destination/$relative" "$file"
        done < <(find "$source" -type f -print0 2>/dev/null)
    else
        cp -f -- "$source" "$destination" || die "cannot copy file: $source"
        record_sync "$destination" "$source"
    fi

    printf '%s\n' "$destination"
}

LEFT_PATH=$(stage_one 1 "$LEFT") || die "could not prepare $LEFT"
RIGHT_PATH=$(stage_one 2 "$RIGHT") || die "could not prepare $RIGHT"
LEFT_LABEL=$(basename -- "$LEFT")
RIGHT_LABEL=$(basename -- "$RIGHT")

mkdir -p -- "$CACHE_DIR" 2>/dev/null || true
{
    printf '\n[%s]\n' "$(date '+%Y-%m-%d %H:%M:%S')"
    printf 'mode=%s\nleft=%s\nright=%s\nleft_path=%s\nright_path=%s\n' \
        "$MODE" "$LEFT" "$RIGHT" "$LEFT_PATH" "$RIGHT_PATH"
} >> "$LOG" 2>&1

status=0
output=$(am start -W --user 0 --activity-clear-task \
        -a "$ACTION" \
        -n "$APP_PACKAGE/$APP_ACTIVITY" \
        --es mode "$MODE" \
        --es left "$LEFT_PATH" \
        --es right "$RIGHT_PATH" \
        --es left_label "$LEFT_LABEL" \
        --es right_label "$RIGHT_LABEL" 2>&1) || status=$?

{
    printf 'am_status=%s\n' "$status"
    printf '%s\n' "$output"
} >> "$LOG" 2>&1

if [ -s "$SYNC_MANIFEST" ] && [ -x "$HOME/bin/meldroid-sync.sh" ]; then
    TIMEOUT_BIN=$(command -v timeout 2>/dev/null || true)
    SYNC_CMD=("$HOME/bin/meldroid-sync.sh" "$SYNC_MANIFEST" "$LOG")
    if [ -n "$TIMEOUT_BIN" ]; then
        SYNC_CMD=("$TIMEOUT_BIN" 14400 "${SYNC_CMD[@]}")
    fi
    SETSID_BIN=$(command -v setsid 2>/dev/null || true)
    if [ -n "$SETSID_BIN" ]; then
        SYNC_CMD=("$SETSID_BIN" "${SYNC_CMD[@]}")
    fi
    nohup "${SYNC_CMD[@]}" >/dev/null 2>&1 &
    printf '[%s] watcher started for %s\n' \
        "$(date '+%Y-%m-%d %H:%M:%S')" "$SYNC_MANIFEST" >> "$LOG"
else
    printf '[%s] watcher not started (manifest=%s, script=%s)\n' \
        "$(date '+%Y-%m-%d %H:%M:%S')" \
        "$([ -s "$SYNC_MANIFEST" ] && echo yes || echo no)" \
        "$([ -x "$HOME/bin/meldroid-sync.sh" ] && echo yes || echo no)" >> "$LOG"
fi

case "$output" in
    *"Activity not started"*|*"Unable to find explicit activity class"*|*"Error: Activity class"*|*"Error: Activity not started"*)
        die "Meldroid did not start: $output"
        ;;
esac

case "$output" in
    *"Starting: Intent"*) exit 0 ;;
esac

[ "$status" -eq 0 ] && exit 0
die "could not launch Meldroid: $output"
