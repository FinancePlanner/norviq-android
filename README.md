# Norviq for Android

The Android app of Norviq, in Kotlin and Jetpack Compose. It does what the iOS app does, on the same
backend.

**Status:** foundations. The app has its theme, its texts in English and Portuguese, the network and
session core, and five tabs whose screens are still placeholders. Signing in comes next; a debug build
has a button that goes in without an account.

## What you need

- JDK 21. The JDK 26 that a shell may have by default does not work.
- The Android SDK with its command-line tools. `scripts/install-sdk.sh` adds the packages the build
  needs.
- Python 3, for the importers of texts and colors.

On the Mac this is made on, all of it is in `/Volumes/PortableSSD/Android`, with every cache. Run this
first in each new shell, before Gradle, `sdkmanager`, `adb` or the emulator:

```sh
source scripts/env.sh
```

Anywhere else, set `JAVA_HOME` and `ANDROID_HOME` yourself and leave `env.sh` alone.

## First build

```sh
scripts/install-hooks.sh
./gradlew :app:assembleDebug
```

The first line adds the commit hook, once per clone. It formats what you commit and runs detekt.

`:app:installDebug` puts the app on a phone or an emulator. A debug build talks to a backend on your own
machine, port 8080. The keys of the crash and analytics services are optional:
`local.properties.example` names them.

## Checks

```sh
scripts/ci.sh
```

CI runs the same script, without comparing the
[pictures of the screens](docs/CONTRIBUTING.md#pictures-of-the-screens), and also the tests on an
emulator. The top of the script says how to run a part of it. While working, this is faster:

```sh
./gradlew :app:testDebugUnitTest detekt spotlessApply
```

## Texts

They come from the iOS app and are never typed here. To take over what is new there, with a checkout of
the iOS app at `../norviq-ios/financeplan`:

```sh
ios=../norviq-ios/financeplan
git -C "$ios" fetch origin main
git -C "$ios" show origin/main:financeplan/Localizable.xcstrings > /tmp/catalog
python3 tools/strings/import_xcstrings.py --xcstrings /tmp/catalog --commit "$(git -C "$ios" rev-parse --short=7 origin/main)"
```

It stops and says so when a text names something only Apple has. `python3
tools/strings/import_xcstrings.py --help` explains the files beside it.

## More

- [CLAUDE.md](CLAUDE.md): the rules of this code
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): how it is built up
- [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md): checks, pictures, dependencies, builds for testers
- [docs/dependencies.md](docs/dependencies.md): every library, its license and why it is here
