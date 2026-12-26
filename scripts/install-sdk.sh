#!/usr/bin/env bash
# Installs the packages of the Android SDK that the build needs into $ANDROID_HOME, and accepts their licences. The
# build never does it by itself (android.builder.sdkDownload in gradle.properties).
#
#   scripts/install-sdk.sh            what scripts/ci.sh needs
#   scripts/install-sdk.sh emulator   more packages, by the names sdkmanager has for them
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
if [ -d "${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}" ]; then
    # shellcheck source=scripts/env.sh
    source scripts/env.sh
fi

version() { sed -n "s/^$1 = \"\(.*\)\"/\1/p" gradle/libs.versions.toml; }

packages=(
    "platform-tools"
    "platforms;android-$(version compileSdk).$(version compileSdkMinor)"
    # The Android Gradle Plugin picks this one. When it moves, the build fails and names the new one.
    "build-tools;36.0.0"
    "$@"
)

sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
# sdkmanager stops reading once every licence is accepted, and that ends `yes` with an error.
(yes || true) | "$sdkmanager" --licenses >/dev/null
# Its progress bar goes to standard output, and its errors do not.
"$sdkmanager" --install "${packages[@]}" >/dev/null
