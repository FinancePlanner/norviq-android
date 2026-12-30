# Dependencies

Every library and Gradle plugin declared in `gradle/libs.versions.toml`, plus the one plugin in
`settings.gradle.kts`. License and publisher come from each artifact's published POM, read on
2026-12-24, on 2026-12-26 for the entries added then, and on 2026-12-30 for `androidx.biometric` and `androidx.browser`. A new or upgraded entry changes this table in the same commit.

**Owner approval: pending.** No scanner vetted this list; the owner approves it by hand.

## For the owner to look at

1. **JUnit 4** is under the Eclipse Public License 1.0, the only license here that is not
   permissive. It is weak copyleft and test-only: nothing of it ships in the app.
2. **OkHttp** names Square in its POM, but its GitHub repository `square/okhttp` now redirects to
   `lysine-dev/okhttp`. The move is legitimate: it is the same repository, created in 2012, and the
   [changelog for 5.5.0](https://github.com/lysine-dev/okhttp/blob/master/CHANGELOG.md) says
   OkHttp, Retrofit, Okio and SQLDelight joined the Commonhaus Foundation and that OkHttp's
   artifacts are signed with a new key. Nothing to decide.
3. **detekt** is an alpha, a build tool only. Its latest stable, 1.23.8, silently skips the Compose
   rules.

## Libraries

| Coordinate | Version | License | Publisher | Purpose |
| --- | --- | --- | --- | --- |
| `androidx.activity:activity-compose` | 1.13.0 | Apache-2.0 | The Android Open Source Project | `ComponentActivity.setContent`, back handling |
| `androidx.annotation:annotation` | 1.11.0 | Apache-2.0 | The Android Open Source Project | `@StringRes` in the navigation models. Compose brings it anyway |
| `androidx.biometric:biometric` | 1.4.0 | Apache-2.0 | The Android Open Source Project | Asks for the fingerprint, the face or the PIN of the phone, for the app lock. Raises `androidx.fragment` from 1.5.4 to 1.6.2 and brings no other library: the `androidx.appcompat` it needs is there already. Adds the permissions `USE_BIOMETRIC` and `USE_FINGERPRINT`, which Android grants without asking |
| `androidx.browser:browser` | 1.10.0 | Apache-2.0 | The Android Open Source Project | Opens the page of a sign-in provider in a Custom Tab. Brings no other library and raises none: all it needs is there already |
| `androidx.compose:compose-bom` | 2026.11.01 | Apache-2.0 | The Android Open Source Project (from its group; the POM names nobody) | Pins every Compose artifact to one tested set |
| `androidx.compose.material3:material3` | 1.5.0 | Apache-2.0 | The Android Open Source Project | Material 3 components |
| `androidx.compose.ui:ui` | 1.13.0 | Apache-2.0 | The Android Open Source Project | Compose UI core |
| `androidx.compose.ui:ui-tooling` | 1.13.0 | Apache-2.0 | The Android Open Source Project | Preview rendering, debug builds only |
| `androidx.compose.ui:ui-tooling-preview` | 1.13.0 | Apache-2.0 | The Android Open Source Project | `@Preview` annotations |
| `androidx.compose.ui:ui-test-junit4` | 1.13.0 | Apache-2.0 | The Android Open Source Project | Compose UI tests |
| `androidx.compose.ui:ui-test-manifest` | 1.13.0 | Apache-2.0 | The Android Open Source Project | Test activity for Compose UI tests, debug only |
| `androidx.datastore:datastore-preferences` | 1.3.0 | Apache-2.0 | The Android Open Source Project | Settings storage |
| `androidx.lifecycle:lifecycle-process` | 2.11.1 | Apache-2.0 | The Android Open Source Project | When the app as a whole comes to the front, which observers of the session are told. Also in a test of the TelemetryDeck sink. That SDK brings it anyway |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.11.1 | Apache-2.0 | The Android Open Source Project | Lifecycle-aware state collection |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | 2.11.1 | Apache-2.0 | The Android Open Source Project | View models that live as long as one session |
| `androidx.lifecycle:lifecycle-viewmodel-navigation3` | 2.11.1 | Apache-2.0 | The Android Open Source Project | View models scoped to a navigation entry |
| `androidx.navigation3:navigation3-runtime` | 1.2.2 | Apache-2.0 | The Android Open Source Project | Navigation 3 back stack and entries |
| `androidx.navigation3:navigation3-ui` | 1.2.2 | Apache-2.0 | The Android Open Source Project | Navigation 3 display |
| `androidx.room3:room3-runtime` | 3.0.3 | Apache-2.0 | The Android Open Source Project | Local database, first used in stage 3a |
| `androidx.room3:room3-compiler` | 3.0.3 | Apache-2.0 | The Android Open Source Project | Room code generation (KSP), first used in stage 3a |
| `com.google.dagger:hilt-android` | 2.60.1 | Apache-2.0 | Google, Inc. | Dependency injection, Android modules |
| `com.google.dagger:hilt-android-testing` | 2.60.1 | Apache-2.0 | Google, Inc. | A graph for a test that adds classes of its own to it, tests of `app` only |
| `com.google.dagger:hilt-compiler` | 2.60.1 | Apache-2.0 | Google, Inc. | Hilt code generation (KSP) |
| `com.google.dagger:hilt-core` | 2.60.1 | Apache-2.0 | Google, Inc. | Dependency injection, plain JVM modules |
| `javax.inject:javax.inject` | 1 | Apache-2.0 | none named in the POM | `@Qualifier` in the plain Kotlin modules. Hilt brings it anyway |
| `androidx.hilt:hilt-lifecycle-viewmodel-compose` | 1.4.0 | Apache-2.0 | The Android Open Source Project | `hiltViewModel()` in composables |
| `com.squareup.retrofit2:retrofit` | 3.0.0 | Apache-2.0 | Square, Inc. | REST client |
| `com.squareup.retrofit2:converter-kotlinx-serialization` | 3.0.0 | Apache-2.0 | Square, Inc. | JSON bodies for Retrofit |
| `com.squareup.okhttp3:okhttp` | 5.5.1 | Apache-2.0 | Square, Inc. [2] | HTTP client |
| `com.squareup.okhttp3:okhttp-sse` | 5.5.1 | Apache-2.0 | Square, Inc. [2] | Server-sent events, for Q streaming |
| `com.squareup.okhttp3:mockwebserver3` | 5.5.1 | Apache-2.0 | Square, Inc. [2] | Fake HTTP server, tests |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.13.0 | Apache-2.0 | JetBrains Team | JSON |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | 1.11.0 | Apache-2.0 | JetBrains Team | Coroutines and Flow |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.11.0 | Apache-2.0 | JetBrains Team | Main dispatcher |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | 1.11.0 | Apache-2.0 | JetBrains Team | Coroutine tests |
| `io.coil-kt.coil3:coil-compose` | 3.6.3 | Apache-2.0 | Coil Contributors | Image loading |
| `io.coil-kt.coil3:coil-network-okhttp` | 3.6.3 | Apache-2.0 | Coil Contributors | Coil over the app's OkHttp client |
| `com.patrykandpatrick.vico:compose-m3` | 3.3.1 | Apache-2.0 | Patryk Goworowski, Patrick Michalik | Charts |
| `io.sentry:sentry-android-core` | 8.65.1 | MIT | Sentry Team and Contributors | Crash reporting. Not `sentry-android`, which adds session replay |
| `io.sentry:sentry-android-ndk` | 8.65.1 | MIT | Sentry Team and Contributors | Crashes in native code |
| `com.posthog:posthog-android` | 4.0.3 | MIT | PostHog | Product analytics |
| `com.telemetrydeck:kotlin-sdk` | 7.3.1 | MIT | Daniel Jilg | Privacy-friendly analytics |
| `com.squareup.leakcanary:leakcanary-android` | 2.14 | Apache-2.0 | Square, Inc. | Finds memory leaks, debug builds only. Not the 3.0 alphas |
| `androidx.test:monitor` | 1.8.0 | Apache-2.0 | The Android Open Source Project | Gives a test on an emulator its `Context` |
| `androidx.test:runner` | 1.7.0 | Apache-2.0 | The Android Open Source Project | Runs tests on an emulator |
| `junit:junit` | 4.13.2 | EPL-1.0 [1] | JUnit | Unit tests |
| `io.mockk:mockk` | 1.14.12 | Apache-2.0 | Oleksii Pylypenko, Mattia Tommasone | Mocks, tests |
| `app.cash.turbine:turbine` | 1.2.1 | Apache-2.0 | CashApp | Flow tests |
| `org.robolectric:robolectric` | 4.18.1 | MIT | Brett Chabot, Michael Hoisie, Christian Williams | Android framework on the JVM, tests |
| `org.robolectric:android-all-instrumented` | 11-robolectric-6757853-i7, 16-robolectric-13921718-2-i7 | Apache-2.0 | The Android Open Source Project | The builds of Android that Robolectric runs, one for each SDK the tests ask for |
| `io.github.takahirom.roborazzi:roborazzi` | 1.79.0 | Apache-2.0 | takahirom | Screenshot tests |
| `io.github.takahirom.roborazzi:roborazzi-compose` | 1.79.0 | Apache-2.0 | takahirom | Screenshot tests of composables |
| `io.github.takahirom.roborazzi:roborazzi-junit-rule` | 1.79.0 | Apache-2.0 | takahirom | JUnit rule for screenshot tests |
| `com.pinterest.ktlint:ktlint-cli` | 1.8.0 | MIT | Pinterest, Inc. | Kotlin formatter, run by Spotless |
| `dev.detekt:detekt-api` | 2.0.0-alpha.6 [3] | Apache-2.0 | detekt Developers | API for our own rules in `tools/detekt-rules` |
| `dev.detekt:detekt-core` | 2.0.0-alpha.6 [3] | Apache-2.0 | detekt Developers | Reads `detekt.yml` in a test of our own rules |
| `dev.detekt:detekt-test` | 2.0.0-alpha.6 [3] | Apache-2.0 | detekt Developers | Tests of our own rules |
| `dev.detekt:detekt-test-utils` | 2.0.0-alpha.6 [3] | Apache-2.0 | detekt Developers | Tests of our own rules |
| `com.toasttab.android:gummy-bears-api-26` | 0.17.0 | Apache-2.0 | Toast Open Source | What Android 8.0 has of Java, and what D8 adds to it, for the check of the plain JVM modules. Its name follows `minSdk` |
| `org.codehaus.mojo:animal-sniffer` | 1.30.0 | MIT | Kohsuke Kawaguchi, Stephen Connolly | Compares classes with that list, run by its Gradle plugin |
| `io.nlopez.compose.rules:detekt` | 0.6.8 | Apache-2.0 | Nacho Lopez | Compose rules for detekt |

## What the analytics and crash SDKs add to the app

Bytes in the minified release APK, measured on 2026-12-25: the app with all three, less the app without
that one. What two of them share is in neither row. The app it was measured in already had OkHttp,
coroutines and kotlinx.serialization, which ship in any case. Each phone gets the native code of one
ABI; an APK for all of them holds four.

| SDK | On an arm64 phone | APK with all ABIs | Brings along |
| --- | --- | --- | --- |
| Sentry | 1.20 MB, of which native crashes 0.91 MB | 3.71 MB | `sentry-native-ndk` (MIT), `epitaph` (MIT) |
| PostHog | 0.21 MB | 0.21 MB | `gson` and `curtains` (Apache-2.0) |
| TelemetryDeck | 0.20 MB | 0.20 MB | `ktor-client` and `kotlinx-io` (Apache-2.0), `slf4j-api` (MIT), `androidx.appcompat` (Apache-2.0) |

What each of them sends, and what it is kept from sending, is in `core/analytics`: every switch is set
there by hand, and a test holds it. No test can know a switch that did not exist, so after every upgrade
of one of them, and before merging it:

1. Read what is new in its configuration class (`PostHogConfig` and `PostHogAndroidConfig`,
   `SentryOptions` and `SentryAndroidOptions`, `TelemetryDeck.Builder`), and set each new switch by hand.
2. For PostHog, read what it takes from its server (`PostHogRemoteConfig`), and add anything new to the
   answers in `tools/sdk-probe/SdkProbeTest.kt.txt`.
3. Run the probe. It starts the real SDKs with our settings in a throwaway copy of the repo, about a
   minute, with a stub in memory for a server; any other connection fails it:

   ```sh
   scripts/probe-sdks.sh
   ```

   It must end with "All passed". PostHog must start nothing its server asks for, and the run with its
   switches on must start replay and the crash handler, or the first proves nothing.
4. Compare the fields it prints with those of the version before (run it on `main`) and with the privacy
   page. A new field of PostHog is dropped until it is on the list in `PostHogFields.kt`.

## Gradle plugins

`build-logic` compiles against the same plugins through their implementation artifacts (the
`*-gradle-plugin` entries of the catalog); version, license and publisher are the same.

| Plugin ID | Version | License | Publisher | Purpose |
| --- | --- | --- | --- | --- |
| `com.android.application` | 9.5.2 | Apache-2.0 | The Android Open Source Project | Builds the app (AGP) |
| `com.android.library` | 9.5.2 | Apache-2.0 | The Android Open Source Project | Builds Android libraries (AGP) |
| `com.android.lint` | 9.5.2 | Apache-2.0 | The Android Open Source Project | Android Lint on plain JVM modules (AGP) |
| `org.jetbrains.kotlin.jvm` | 2.4.21 | Apache-2.0 | Kotlin Team | Kotlin for plain JVM modules |
| `org.jetbrains.kotlin.plugin.compose` | 2.4.21 | Apache-2.0 | Kotlin Team | Compose compiler |
| `org.jetbrains.kotlin.plugin.serialization` | 2.4.21 | Apache-2.0 | Kotlin Team | Serialization compiler plugin |
| `com.google.devtools.ksp` | 2.3.14 | Apache-2.0 | KSP Team | Annotation processing for Hilt and Room |
| `com.google.dagger.hilt.android` | 2.60.1 | Apache-2.0 | Google, Inc. | Hilt bytecode transform |
| `androidx.room3` | 3.0.3 | Apache-2.0 | The Android Open Source Project | Room schema export, first used in stage 3a |
| `io.github.takahirom.roborazzi` | 1.79.0 | Apache-2.0 | takahirom | Screenshot test tasks |
| `io.sentry.android.gradle` | 6.27.0 | MIT | Sentry Team and Contributors | Uploads mapping files to Sentry |
| `com.diffplug.spotless` | 8.12.0 | Apache-2.0 | Ned Twigg | Formatting gate |
| `dev.detekt` | 2.0.0-alpha.6 [3] | Apache-2.0 | detekt Developers | Static analysis gate |
| `org.jetbrains.kotlinx.kover` | 0.9.11 | Apache-2.0 | JetBrains Team | Coverage gate |
| `com.autonomousapps.dependency-analysis` | 3.21.0 | Apache-2.0 | Tony Robalik | Unused and misplaced dependency gate |
| `ru.vyarus.animalsniffer` | 2.0.1 | MIT | Vyacheslav Rusakov | Finds Java that Android 8.0 lacks in plain JVM modules, where Android Lint does not look |
| `org.gradle.toolchains.foojay-resolver-convention` | 1.0.0 | Apache-2.0 (from its GitHub repository; the POM names none) | Gradle (from its GitHub repository) | Finds a JDK 21 toolchain |

## Checksums

Gradle checks every downloaded file against `gradle/verification-metadata.xml` and fails on one it
does not know. After adding a module, or adding or upgrading a dependency, run this and commit the
result. A new module can need it even with no new library, because it may resolve other versions of
what those libraries pull in.

```sh
source scripts/env.sh
./gradlew --write-verification-metadata sha256 check assembleDebug assembleBeta assembleRelease assembleAndroidTest
```

The command only adds entries. Review the diff: it should name nothing but the change and what the
change pulls in.

Gradle neither records nor checks a POM or module file it has already parsed into its shared cache, so
the command can miss one that a new machine then fails on. To see those, run it once with an empty
`GRADLE_USER_HOME` on the SSD, set after sourcing `env.sh`. Copying only `caches/modules-2/files-2.1` and
`wrapper` into it saves the downloads.

Robolectric would download its builds of Android by itself, past these checksums. Here they are
dependencies, and Robolectric runs offline: `Robolectric.kt` in `build-logic`.

### When Maven Central answers 429

The build asks Google's copy of Maven Central first (`settings.gradle.kts`), so this should be rare. If it still
happens:

Maven Central refuses (429) large files for hours to an address that has downloaded much. So far it refused two of
Robolectric: `nativeruntime-dist-compat` (165 MB) and Android 11 (127 MB). With an empty Gradle home, take such files
from the Gradle home of the SSD:

```sh
source scripts/env.sh
export NORVIQ_LOCAL_MAVEN=/Volumes/PortableSSD/Android/local-maven
cache="$GRADLE_USER_HOME/caches/modules-2/files-2.1/org.robolectric"
folder="$NORVIQ_LOCAL_MAVEN/org/robolectric"
for library in nativeruntime-dist-compat/1.0.20 android-all-instrumented/11-robolectric-6757853-i7; do
    mkdir -p "$folder/$library"
    cp "$cache/$library"/*/* "$folder/$library"
done
shasum "$folder"/*/*/*.jar
```

Each hash must be the one Maven Central publishes, at the address of the file with `.sha1` after it, such as
<https://repo1.maven.org/maven2/org/robolectric/nativeruntime-dist-compat/1.0.20/nativeruntime-dist-compat-1.0.20.jar.sha1>.
Then add the init script to the build. Every library that lies in the folder with its `.pom` comes from there, in that
version, and from nowhere else; everything else comes from the network. Gradle checks the checksums as always. Gradle
plugins are not looked for in the folder.

```sh
./gradlew -I gradle/local-maven.init.gradle.kts :core:datastore:testDebugUnitTest
```

`scripts/ci.sh` adds it by itself when `NORVIQ_LOCAL_MAVEN` is set.
