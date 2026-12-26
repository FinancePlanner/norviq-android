#!/usr/bin/env bash
# Every check of this repository, on a Mac and on Linux. .github/workflows/ci.yml only prepares the machine and calls it.
#
#   scripts/ci.sh                  the parts strings, tokens and gradle
#   scripts/ci.sh strings tokens   only these
#   scripts/ci.sh device-build     builds what the next one installs, before the emulator wants its memory
#   scripts/ci.sh devices          the tests that need Android, on the emulator that runs, or on the one that
#                                  ANDROID_SERIAL names
#
# Two checks compare with another repository of the app. The string catalog is read from a checkout of the iOS app at
# ../norviq-ios/financeplan or in $NORVIQ_IOS_DIR; without one that check is left out, and says so. The design tokens
# are read from a checkout of the web app at ../norviq-web-v2 or in $NORVIQ_WEB_DIR, as last fetched, or else from
# GitHub.
#
# A part that fails does not stop the ones after it. The end says what failed and how long each part took.
set -uo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)" || exit 1

# The Mac keeps its JDK, SDK and caches in one folder. Elsewhere JAVA_HOME and ANDROID_HOME are set by the machine.
if [ -d "${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}" ]; then
    # shellcheck source=scripts/env.sh
    source scripts/env.sh
fi

scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT

IOS_DIR="${NORVIQ_IOS_DIR:-../norviq-ios/financeplan}"
WEB_DIR="${NORVIQ_WEB_DIR:-../norviq-web-v2}"
WEB_TOKENS="https://raw.githubusercontent.com/FinancePlanner/norviq-web-v2/main/design/tokens.json"

check_strings() {
    local status=0 english=core/ui/src/main/res/values/strings.xml commit
    python3 -B -m unittest discover tools/strings || status=1
    # Without the catalog: nothing was edited by hand since the import.
    python3 -B tools/strings/import_xcstrings.py --check || status=1

    commit="$(sed -n 's/.*from norviq-ios \([0-9a-f]*\),.*/\1/p' "$english")"
    if ! git -C "$IOS_DIR" show "$commit:financeplan/Localizable.xcstrings" >"$scratch/catalog" 2>/dev/null; then
        echo "LEFT OUT: comparing the strings with the iOS catalog. No commit $commit in $IOS_DIR."
    elif python3 -B tools/strings/import_xcstrings.py --xcstrings "$scratch/catalog" --check >"$scratch/import"; then
        echo "The strings are what the iOS catalog of $commit gives."
    else
        cat "$scratch/import"
        echo "The strings are not what the iOS catalog of $commit gives." >&2
        status=1
    fi
    return "$status"
}

check_tokens() {
    local status=0 ours=core/designsystem/tokens/tokens.json theirs="$scratch/tokens.json" from
    python3 -B -m unittest discover tools/tokens || status=1
    python3 -B tools/tokens/generate_tokens.py --check || status=1

    if [ -d "$WEB_DIR" ]; then
        from="origin/main in $WEB_DIR"
        git -C "$WEB_DIR" show origin/main:design/tokens.json >"$theirs"
    else
        from="$WEB_TOKENS"
        curl --fail --silent --show-error --location --retry 5 --output "$theirs" "$WEB_TOKENS"
    fi
    if [ ! -s "$theirs" ]; then
        echo "No design tokens from $from." >&2
        return 1
    fi
    if cmp "$theirs" "$ours"; then
        echo "The design tokens are those of $from."
    else
        echo "$ours is not the file of $from. Copy that one, and run tools/tokens/generate_tokens.py." >&2
        status=1
    fi
    return "$status"
}

# Whether a download was refused, by a server that is busy or out of order for a moment. Maven Central answers 429 to
# whoever downloads a lot. The words of Gradle or its wrapper about a download have to stand right before the reason:
# a test or adb can time out too.
was_refused() {
    grep -A 4 -E "Could not (GET|HEAD|download|get resource) |^Downloading https?://" "$1" |
        grep -E "(status|response) code:? (429|5[0-9][0-9])|[Tt]imed out|Connection reset|Remote host terminated" >/dev/null
}

gradle() {
    local try log="$scratch/gradle.log" from=()
    # docs/dependencies.md: one large file from a folder, for a run with an empty Gradle home.
    [ -n "${NORVIQ_LOCAL_MAVEN:-}" ] && from=(-I gradle/local-nativeruntime.init.gradle.kts)
    for try in 1 2 3 4; do
        ./gradlew --continue "${from[@]+"${from[@]}"}" "$@" 2>&1 | tee "$log"
        [ "${PIPESTATUS[0]}" -eq 0 ] && return 0
        was_refused "$log" || return 1
        # Only a download is tried again, never a test: one that fails now and then is broken.
        if [ "$try" -eq 4 ] || grep -q "There were failing tests" "$log"; then
            # For ci.yml, which then keeps what was downloaded.
            [ -n "${GITHUB_OUTPUT:-}" ] && echo "download-refused=true" >>"$GITHUB_OUTPUT"
            return 1
        fi
        echo "A DOWNLOAD FAILED. Trying again in $((try * 2)) minutes; what is done stays done."
        sleep "$((try * 120))"
    done
}

check_gradle() {
    gradle check verifyRoborazziDebug assembleBeta assembleRelease && scripts/check-markers.sh
}

build_device_tests() {
    gradle assembleDebug assembleDebugAndroidTest
}

check_devices() {
    gradle connectedDebugAndroidTest
}

run() {
    case "$1" in
        strings) check_strings ;;
        tokens) check_tokens ;;
        gradle) check_gradle ;;
        device-build) build_device_tests ;;
        devices) check_devices ;;
        *) echo "There is no part \"$1\". There are strings, tokens, gradle, device-build and devices." >&2 && return 1 ;;
    esac
}

failed=0
[ "$#" -eq 0 ] && set -- strings tokens gradle
for part in "$@"; do
    echo "== $part"
    started=$SECONDS
    result=passed
    run "$part" || { result=FAILED && failed=1; }
    printf '%-12s %s in %d s\n' "$part" "$result" "$((SECONDS - started))" >>"$scratch/summary"
done
echo "== Summary"
cat "$scratch/summary"
exit "$failed"
