#!/usr/bin/env bash
# Looks into the release and beta app, as built, for the annotations that tell the network code what is special about a
# call (CallMarkers.kt). R8 drops an annotation it takes for unused, without a word, and a test sees nothing of it. Then a
# sign-in would send a token, or a wrong code end the session.
#
#   scripts/check-markers.sh       after ./gradlew assembleBeta assembleRelease
#
# Each marker has to be in the app, which today only the rules in core/network/consumer-rules.pro see to. Once an API
# method carries it, it has to be on a method there too, where Retrofit can read it at run time.
#
# Kotlin has many ways to write an annotation: with its package, in a list, under another name. So every line that has
# the name of a marker counts as a use, but for the few that are known to be none. One too many fails, one missed would
# not.
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
if [ -d "${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}" ]; then
    # shellcheck source=scripts/env.sh
    source scripts/env.sh
fi

scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT

package=org.norviq.core.network
definitions=core/network/src/main/kotlin/org/norviq/core/network/CallMarkers.kt
dexdump="$(find "$ANDROID_HOME/build-tools" -name dexdump | sort | tail -1)"
# With whatever stands before it on the line, such as internal, but not in a comment.
markers="$(sed -n 's/^[^/*]*annotation class \([A-Za-z]*\).*/\1/p' "$definitions")"
if [ -z "$markers" ]; then
    echo "No annotation class in $definitions" >&2
    exit 1
fi

# Prints the lines that use marker $1, which may be none.
uses() {
    # 1 is "not found", and more is an error: with submodule.recurse on, as ~/.gitconfig can have it, git refuses.
    local searched=0
    git -c submodule.recurse=false grep -nwF --no-color --no-column --untracked -e "$1" -- '*/src/main/*.kt' \
        >"$scratch/found" || searched=$?
    if [ "$searched" -gt 1 ]; then
        echo "Git could not search for @$1 (exit $searched), so nobody knows whether a method carries it." >&2
        return 1
    fi
    awk -v marker="$1" '{
        text = $0
        sub(/^[^:]*:[0-9]+:[ \t]*/, "", text)
        gsub(/\/\*+[^*]*\*\//, "", text)
        gsub("annotation class " marker, "", text)
        gsub("isMarked<" marker ">", "", text)
        isComment = text ~ /^[ \t]*\/\// || (text ~ /^[ \t]*(\/\*|\*)/ && text !~ /\*\//)
        isImport = text ~ /^import [A-Za-z0-9_.]+[ \t]*$/
        if (index(text, marker) && !isComment && !isImport) print
    }' "$scratch/found"
}

status=0
for build in release beta; do
    mkdir "$scratch/$build"
    unzip -q "app/build/outputs/apk/$build/app-$build-unsigned.apk" 'classes*.dex' -d "$scratch/$build"
    for dex in "$scratch/$build"/*.dex; do "$dexdump" -a "$dex"; done >"$scratch/$build.txt"
    for marker in $markers; do
        used="$(uses "$marker")"
        # What R8 calls it.
        name="$(sed -n "s/^$package\.$marker -> \(.*\):$/\1/p" "app/build/outputs/mapping/$build/mapping.txt" | tr . /)"
        if [ -z "$name" ] || ! grep -qF "Class descriptor  : 'L$name;'" "$scratch/$build.txt"; then
            echo "$build: @$marker is gone. See core/network/consumer-rules.pro." >&2
            status=1
        elif [ -z "$used" ]; then
            echo "$build: @$marker is there. No method carries it yet."
        elif grep -qF "VISIBILITY_RUNTIME L$name;" "$scratch/$build.txt"; then
            echo "$build: @$marker is there, and on a method."
        else
            echo "$build: @$marker is on no method that is left. R8 has dropped it, or nothing calls the method." >&2
            echo "Used here:"$'\n'"$used" >&2
            status=1
        fi
    done
done
exit "$status"
