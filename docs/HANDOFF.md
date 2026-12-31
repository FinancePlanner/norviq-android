# Handoff

Where the app stands and how to go on, for whoever picks it up next, on any machine. Tick a box in the
commit that does the step. The rules for handing over are in [CLAUDE.md](../CLAUDE.md), "Handoff". The
detailed plans, the list of every task and the comparison with the iOS app are in the private repository
`FinancePlanner/norviq-docs`; its `superpowers/plans/android/HANDOFF.md` is the longer version of this file.

## Where it stands

State of 29 December 2026.

- **Works:** the app starts, with five tabs of placeholder screens, on phones and tablets, in English and
  Portuguese. Network and session core, encrypted storage, design system, analytics, and every check in CI.
- **In progress:** stage 1, sign-in and onboarding. The rules and the types underneath are there. No screen
  uses them yet, so nobody can sign in. A debug build has a button that goes in without an account.
- **Not started:** everything after stage 1.

## Set up a machine

1. Clone this repository, `norviq-ios` (as `norviq-ios/financeplan`), `norviq-web-v2` and `norviq-backend-v2`
   side by side in one folder. The checks compare texts and colors with the first two.
2. Clone the private documents into the same folder: `gh repo clone FinancePlanner/norviq-docs docs`.
3. Install JDK 21, the Android SDK with command-line tools 23.0, and Python 3. Set `JAVA_HOME` and
   `ANDROID_HOME`. The [README](../README.md) has the rest, and the case of the Mac with the external drive.
4. `scripts/install-sdk.sh`, `scripts/install-hooks.sh`, then `scripts/ci.sh`. It has to be green before you
   change anything. No key is needed.

## What is tested

- [x] Unit and screenshot tests, lint, formatting, coverage: `scripts/ci.sh`, on every pull request
- [x] The tests that need Android, on emulators of API 26 and 37.2: on `main`, after each merge
- [ ] Signing in with Google, Apple and X on a device
- [ ] A release build on a real phone

## Next steps, in order

Stage 1, sign-in and onboarding:

- [x] The signed-out visit ends with every sign-in
- [x] Rules of the sign-in and sign-up forms
- [x] Types on the wire: sign-in, providers, onboarding
- [x] The user's name in the session
- [x] Small stores: onboarding, app lock, security code, a sign-in under way with a provider
- [x] An answer of the server knows whether it came from production or staging
- [x] `core/data`: the requests for sign-in, sign-up, password reset and codes
- [x] `core/data`: session start and sign-out
- [x] Onboarding: the state on the server, and which step comes next
- [x] Onboarding: the answers go up after the sign-in
- [x] App lock: the security code
- [x] App lock: when the app locks and what opens it. No screen shows it yet
- [x] App lock: the phone's own prompt for the finger, the face or the PIN
- [x] Signing in with a provider: the flow, and finishing it in another process. Nothing calls it yet
- [x] Signing in with a provider: the browser, a Custom Tab, and the way back into the app. No screen calls it yet, and
  it has not run with a real account
- [x] Linked accounts: the list, and connecting one. No screen uses it yet
- [x] Shared components for these screens. No screen uses them yet
- [x] The texts of these screens that the iOS catalog does not have (`strings_stage1.xml`), in English; in Portuguese
  only the title of the device prompt and the two link words. No screen shows them yet
- [ ] The title of the phone's unlock prompt comes from the texts, in the app's language. Committed as `wip`
  (31 December): `UnlockPromptTitleTest`, `AppLockManagerImplTest`, the Hilt graph, lint and `scripts/ci.sh`
  have not run on it. `Stage1StringsTest` has not run since its last small change either
- [ ] Screens: sign-in, sign-up, password reset, code by app or e-mail, app lock
- [ ] Screens: questionnaire and what follows the first sign-in
- [ ] The start of the app decides between them
- [ ] Device tests, review of the whole stage

After that: Today, settings, billing and push; portfolio and stocks; expenses and reports; Q; tax, goals and
planning; markets, crypto and news; community; bank and broker connections; launch.

## Waits for something else

- Signing in with Google needs a setting in the Google console.
- Stage 2 needs accounts for push and for purchases, and the backend part of push for Android.
- No public release before the Apple logo (`core/designsystem/src/main/res/drawable/ds_ic_apple_logo.xml`) is
  replaced by Apple's own artwork. For that the owner has to accept Apple's licence.

## Traps

- One Gradle run at a time, and none beside Xcode or an emulator: a laptop gets so slow that tests with a time
  limit fail for no other reason.
- Tests of races depend on the number of processors. Try 2 and 4:
  `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=2`.
- Command-line tools 12 make an emulator of Android 17 that never starts. It also wants 4 GB of memory.
- The iOS code is the behavior spec, but its bugs are not copied. See [CLAUDE.md](../CLAUDE.md).
- The Go handlers and their JSON tags say what is on the wire. The `openapi.yaml` of the backend is behind.
- This repository is public. No user data, no keys, and nothing from the private documents.
