# Contributing

Work on a branch, never on `main`. [CLAUDE.md](../CLAUDE.md) has the rules of the code.

## Checks

`scripts/ci.sh` has every check. CI only prepares a machine and calls it. There is no GitHub repository
yet, so the workflows have never run; the script has, on the Mac and in a Linux container.

| Part | What it finds |
| --- | --- |
| `strings` | Texts that somebody edited by hand, or that the importer would write otherwise |
| `tokens` | Colors and sizes that are not those of the web app, or not what the generator writes |
| `gradle` | Everything on `check`: formatting, detekt, Android Lint, unit tests, coverage, pictures, unused dependencies, resource names, module boundaries, and Java that Android 8.0 does not have. Then the beta and the release build, and [what R8 must not drop](#what-r8-must-not-drop) |
| `device-build` | Nothing: it builds what `devices` installs |
| `devices` | Runs only when asked for: the tests that need an emulator |

A new check goes on `check` in `build-logic`, or into `scripts/ci.sh` when it is no Gradle task. Never
into the workflow alone.

### Two traps

- After a change in `tools/detekt-rules`, run `./gradlew --stop`. The Gradle daemon keeps the old rules,
  and new ones silently do not run. This stops the daemons of this Gradle home only.
- `CodeDetektCannotRead` means that detekt did not find the type of something, so our rules would miss
  it. Write it so that detekt can (`serializer<X>()`, not `X.serializer()`), or put what it lacks on its
  classpath in `Detekt.kt`.

## Tests on an emulator

CI runs them after a merge to `main`, on Android 8.0 and on the latest. Here, the emulator has to be made
once. On a Mac with an Intel processor, write `x86_64` for `arm64-v8a`:

```sh
source scripts/env.sh
scripts/install-sdk.sh emulator "system-images;android-26;default;arm64-v8a"
avdmanager create avd --name norviq_api26 --package "system-images;android-26;default;arm64-v8a" --device pixel
```

Build first and start the emulator afterwards, for both want much memory:

```sh
source scripts/env.sh
scripts/ci.sh device-build
emulator -avd norviq_api26 -no-window -no-audio -no-boot-anim -no-snapshot -port 5580 &
adb -s emulator-5580 wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 1; done'
ANDROID_SERIAL=emulator-5580 scripts/ci.sh devices
adb -s emulator-5580 emu kill
```

Always name the device. Without `ANDROID_SERIAL`, Gradle installs on every device that is connected.

## Pictures of the screens

Tests draw screens and components and compare them with the pictures in `src/test/snapshots`. When a
change is meant, record them again, look at each one that changed, and commit it with the change:

```sh
./gradlew recordRoborazziDebug
git status --short '*.png'
```

Record them on the Mac. Linux draws the same, and CI compares them there. The one exception is
`proGateWithoutBlur`, whose pictures of Android 11 differ at the edge of round corners, by what no eye
sees: on Linux that test is skipped, and says why.

## What R8 must not drop

A release is smaller than what the tests run, and R8 says nothing about what it takes for unused.
`scripts/check-markers.sh` looks into the beta and release app for `@NoAuth`, `@MfaCapable` and
`@UnauthorizedIsAnswer`. The rules in `core/network/consumer-rules.pro` keep the three themselves: without them all are
gone, and the script fails. Then it looks at every API method that carries one, before R8 and after:

- A method that is still in the app needs each of its markers there, or the script fails and names both.
- A method that nothing calls yet was removed by R8, so no call can go out without its marker. The script names it and
  goes on. Look at that list after connecting a screen: what the screen calls must have moved to "on a method".
- If it cannot tell which of the two it is, it fails. So it does if the app has a method with a marker that R8 did not list
  as kept.

It cannot see whether the call goes out as it should. **Once there is a screen to sign in with,** sign in with the beta on
an emulator: only that proves it.

## Dependencies

[dependencies.md](dependencies.md) says how to add one and what to do when a download is refused.
Renovate proposes updates once the repository is on GitHub.

## A build for testers

`release-internal.yml` builds the release bundle, signs it and puts it on Google Play's internal track,
as a draft that somebody releases in the Play Console. It is started by hand, on `main`, and does
nothing until the repository variable `PLAY_UPLOAD_ENABLED` is `true`. **It has never run.** Before it
can:

1. The app exists in the Play Console, and the first bundle was uploaded there by hand. Google wants
   that.
2. The GitHub environment `play-internal` has these secrets: `UPLOAD_KEYSTORE_BASE64`,
   `UPLOAD_KEYSTORE_PASSWORD`, `UPLOAD_KEY_ALIAS`, `UPLOAD_KEY_PASSWORD`, `PLAY_SERVICE_ACCOUNT_JSON`,
   and the three keys of `local.properties.example`.
3. `versionCode` in `app/build.gradle.kts` is higher than in the last upload.
4. **Sentry gets the mapping file.** This is missing, and it has to be there before the first build that
   a tester has.

The mapping file says what R8 has renamed. Without it, a crash in Sentry is a list of names like
`a.b.c`, and nobody can say where it happened. Google Play finds the file in the bundle, and the
workflow keeps it for 90 days, but Sentry has nothing. The plugin that sends it,
`io.sentry.android.gradle`, is in the version catalog and not applied, because it needs a token of the
owner. That is planned for stage 2.
