# shellcheck shell=bash
# Source this before any Gradle, sdkmanager, avdmanager, adb or emulator command:
#
#   source scripts/env.sh
#
# Everything (JDK, SDK, Gradle caches, AVDs, Android prefs) lives on the SSD.
# Nothing may be installed or cached under the home directory. Each path can be
# overridden by exporting the variable before sourcing this file, and the toolchain
# root itself by exporting NORVIQ_TOOLCHAIN (default /Volumes/PortableSSD/Android).

NORVIQ_TOOLCHAIN="${NORVIQ_TOOLCHAIN:-/Volumes/PortableSSD/Android}"

export JAVA_HOME="${JAVA_HOME:-$NORVIQ_TOOLCHAIN/jdk-21/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$NORVIQ_TOOLCHAIN/sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$NORVIQ_TOOLCHAIN/gradle-home}"
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$NORVIQ_TOOLCHAIN/user-home}"
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$NORVIQ_TOOLCHAIN/avd}"

export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
