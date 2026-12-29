#!/usr/bin/env bash
# Starts PostHog, TelemetryDeck and Sentry with our settings and prints what they do and which fields they send.
# Run it after every upgrade of one of them; docs/dependencies.md says what to look at.
#
#   scripts/probe-sdks.sh
#
# The tests of the app never start an SDK, so this works on a throwaway copy of the repo, with whatever is not
# committed yet. Servers are played by a stub in memory (tools/sdk-probe), and any other connection fails the run.
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
scratch="${TMPDIR:-/tmp}"
if [ -d "${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}" ]; then
    # shellcheck source=scripts/env.sh
    source scripts/env.sh
    scratch="$NORVIQ_TOOLCHAIN/tmp"
    mkdir -p "$scratch"
fi
copy="$(mktemp -d "$scratch/sdk-probe.XXXXXX")"
trap 'rm -rf "$copy"' EXIT

# A file that was deleted but not committed is still listed, and must not stop the copy.
git ls-files -z --cached --others --exclude-standard |
    while IFS= read -r -d '' file; do [ ! -e "$file" ] || printf '%s\0' "$file"; done |
    tar --null -T - -cf - | tar -xf - -C "$copy"

tests="$copy/core/analytics/src/test/kotlin/org/norviq/core/analytics"
cp tools/sdk-probe/SdkProbeTest.kt.txt "$tests/SdkProbeTest.kt"

# One process each: closing an SDK does not make it forget everything.
status=0
for probe in $(sed -n '/^    @Test$/{n;s/^    fun \([A-Za-z]*\)() {$/\1/p;}' "$tests/SdkProbeTest.kt"); do
    echo "== $probe"
    "$copy/gradlew" -p "$copy" --quiet :core:analytics:testDebugUnitTest --tests "*SdkProbeTest.$probe" || status=$?
    result="$(echo "$copy"/core/analytics/build/test-results/testDebugUnitTest/*SdkProbeTest.xml)"
    [ -e "$result" ] || continue
    sed -n -e 's/^.*PROBE //p' -e 's/^.*<failure message="\([^"]*\)".*$/FAILED: \1/p' "$result"
done
if [ "$status" = 0 ]; then echo "== All passed. Now compare the fields above with the privacy page."; fi
exit "$status"
