#!/usr/bin/env bash
# Looks into the release and beta app, as built, for the annotations that tell the network code what is special about a
# call (CallMarkers.kt). R8 drops an annotation it takes for unused, without a word, and a test sees nothing of it. Then a
# sign-in would send a token, or a wrong code end the session.
#
#   scripts/check-markers.sh       after ./gradlew assembleBeta assembleRelease
#
# How it does that is in tools/markers/check_markers.py.
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
if [ -d "${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}" ]; then
    # shellcheck source=scripts/env.sh
    source scripts/env.sh
fi
python3 -B -m unittest discover tools/markers
python3 -B tools/markers/check_markers.py
