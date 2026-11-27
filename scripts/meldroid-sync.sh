#!/data/data/com.termux/files/usr/bin/bash
# Copy app-saved staged files back to their original Termux paths.
#
# The wrapper writes one "staged<TAB>original<TAB>sig" line per staged file,
# where sig is the staged file's size:mtime at staging time. This watcher
# copies back only when the staged file itself changes after that baseline,
# which distinguishes "the app saved this" from "the original was edited after
# staging". The baseline is rewritten after each copy, so one save is applied
# once and a restart does not re-copy old snapshots.
#
# It is intentionally polling: no inotify package is assumed on this device.

set -u
export PATH="/data/data/com.termux/files/usr/bin:$PATH"

if command -v termux-wake-lock >/dev/null 2>&1; then
    termux-wake-lock >/dev/null 2>&1 || true
    trap 'termux-wake-unlock >/dev/null 2>&1 || true' EXIT INT TERM
fi

manifest="${1:?manifest path required}"
log="${2:-/dev/null}"

sync_sig() {
    stat -c '%s:%Y' -- "$1" 2>/dev/null
}

update_baseline() { # manifest staged newsig
    local m="$1" staged="$2" newsig="$3" tmp
    tmp="$m.tmp.$$"
    if awk -F'\t' -v OFS='\t' -v s="$staged" -v n="$newsig" \
        '$1 == s { print $1, $2, n; next } { print }' \
        "$m" >"$tmp" 2>/dev/null; then
        mv -f -- "$tmp" "$m" 2>/dev/null || rm -f -- "$tmp"
    else
        rm -f -- "$tmp"
    fi
}

while :; do
    while IFS=$'\t' read -r staged original baseline; do
        [ -n "$staged" ] || continue
        [ -f "$staged" ] || continue
        [ -n "$baseline" ] || continue
        current=$(sync_sig "$staged") || continue
        [ "$current" = "$baseline" ] && continue
        mkdir -p -- "$(dirname -- "$original")" 2>/dev/null || true
        if cp -f -- "$staged" "$original" 2>/dev/null; then
            printf '[%s] synced %s -> %s\n' \
                "$(date '+%Y-%m-%d %H:%M:%S')" "$staged" "$original" >> "$log"
            update_baseline "$manifest" "$staged" "$current"
        fi
    done < "$manifest"
    sleep 2
done
