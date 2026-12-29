# shellcheck shell=bash
# Source this before any Gradle, sdkmanager, avdmanager, adb or emulator command:
#
#   source scripts/env.sh
#
# Everything (JDK, SDK, Gradle caches, AVDs, Android prefs) lives on the SSD.
# Nothing may be installed or cached under the home directory. This file replaces
# whatever the shell already exports, because a login shell may point these variables
# at another project's toolchain. The only override is the toolchain root: export
# NORVIQ_TOOLCHAIN (default /Volumes/PortableSSD/Android) before sourcing.

NORVIQ_TOOLCHAIN="${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}"

export JAVA_HOME="$NORVIQ_TOOLCHAIN/jdk-21/Contents/Home"
export ANDROID_HOME="$NORVIQ_TOOLCHAIN/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$NORVIQ_TOOLCHAIN/gradle-home"
export ANDROID_USER_HOME="$NORVIQ_TOOLCHAIN/user-home"
export ANDROID_AVD_HOME="$NORVIQ_TOOLCHAIN/avd"

export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
