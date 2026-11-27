#!/usr/bin/env bash
# Open two files in a terminal Emacs ediff session from Yazi or Dired.
# Uses an existing Emacs server when one is running; otherwise starts a
# terminal Emacs for the session.

set -u

if [ "$#" -ne 2 ]; then
    printf 'ediff: expected two files (got %s)\n' "$#" >&2
    exit 1
fi

for path in "$1" "$2"; do
    if [ ! -f "$path" ]; then
        printf 'ediff: not a regular file: %s\n' "$path" >&2
        exit 1
    fi
done

form=$(python3 -c 'import json,sys; print("(ediff-files %s %s)" % (json.dumps(sys.argv[1]), json.dumps(sys.argv[2])))' "$1" "$2") || {
    printf 'ediff: could not build the Emacs form\n' >&2
    exit 1
}

if emacsclient -e '(+ 1 1)' >/dev/null 2>&1; then
    exec emacsclient -t --eval "$form"
fi

exec emacs -nw --eval "$form"
