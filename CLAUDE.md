# Norviq for Android

Native Android app, Kotlin and Compose. Start with [README.md](README.md);
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) has the layers and conventions,
[docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) the checks and how to pass them.

Run `source scripts/env.sh` before any Gradle, `sdkmanager`, `adb` or emulator command. Nothing is
installed or cached under the home folder.

## The iOS code is the behavior spec

What a screen does is in the Swift code, `../norviq-ios/financeplan`, not in its README. Two exceptions:

- A bug of iOS is not copied. It is fixed on both platforms, and each difference is written down.
- What nothing reaches is not ported (below).

What is on the wire is in the Go handlers and their JSON tags, `../norviq-backend-v2`. Its
`openapi.yaml` is out of date.

To go on with the work, start with [docs/HANDOFF.md](docs/HANDOFF.md). The plans are not in this
repository, which is public: they are in the private `FinancePlanner/norviq-docs`, cloned as `../docs`,
under `superpowers/plans/android/`. The log of the work is in `.superpowers/sdd/`, which git ignores, with
a copy beside the plans. Nothing of either is copied here.

## Rules

- `minSdk` 26, `targetSdk` 36, `compileSdk` with its minor version in `gradle/libs.versions.toml`, JDK
  21. Application ID `org.norviq.app`, with `.beta` and `.debug` for those builds. Packages:
  `org.norviq.app`, `org.norviq.core.<name>`, `org.norviq.feature.<area>`.
- Unit tests run in the debug build only: the task is `testDebugUnitTest`, and there is no
  `testBetaUnitTest`.
- Versions are only in `gradle/libs.versions.toml`, each the latest stable release, looked up and not
  remembered. A new library, or a new module, needs new checksums and a row:
  [docs/dependencies.md](docs/dependencies.md).
- What two modules need in their build files goes in a convention plugin, in `build-logic`.
- No XML layouts.
- Only `:app` depends on a feature module.
- No gate is weakened to get something through: no baseline, no looser comparison, no blanket
  suppression.
- Android Lint: every warning is an error, and `:app` checks all modules it takes in. Only a missing
  translation is let through, as a note. Text written into a layout or a composable is an error.
- No text in code. It comes from the iOS catalog, through `tools/strings`. The resource files are
  generated. What the catalog does not have is written by hand into `strings_stage1.xml` of `:core:ui`.
- No color or size of the design system by hand either. `tools/tokens` generates them from the file that
  web, iOS and Android share.
- Money: `Double` where Swift has `Double`, `BigDecimal` where Swift has `Decimal`, never `Float`.
- A money or date field of a wire type never has a default that is not null. A null from the server
  would turn into it without an error.
- `release` talks to production and nothing else; `AppEnvironment` has the addresses. Never use
  `api-staging.norviq.org`: it wants a key that must not be in an app.
- No secrets in the repository. A key that is missing switches its service off and breaks nothing.

<!-- ui-rules:shared -->

## UI/UX rules

These rules override default template patterns and win over this repo's `DESIGN.md`, except where a rule allows the repo's own choice. Prefer calm, restrained, utility-first interfaces over decorative chrome.

- **Tokens only:** Use semantic design tokens for color, spacing and type. NEVER hardcode hex values, arbitrary paddings or unapproved font weights in components.
- **No starter-kit look:** Do NOT default to purple-pink/blue gradients, Inter/Roboto/Manrope/DM Sans unless configured by this repo, or one corner radius on every element. Define distinct surface, border and interactive radii.
- **Stop boxing everything:** NEVER nest bordered boxes inside bordered cards. Use whitespace, typography and hairline dividers first. Keep thick single-sided colored borders for real alerts and callouts.
- **Cut badge and icon noise:** No decorative tinted pills, static "LIVE" dots, or "NEW"/"BETA"/"AI" chips on headings. No icons in translucent tinted squares on every row or card. No emojis in headings, nav labels or buttons.
- **Typography discipline:** Use sentence case for headings, buttons and tabs. NEVER add tiny all-caps eyebrow labels above headings, monospace fonts on non-developer labels, or bold sans headlines with one italic serif accent word.
- **Tight, specific copy:** Use concrete verbs on buttons ("Save invoice", "Delete account"), never "Submit" or "Continue". No subtitles under obvious nav items, no paragraphs explaining self-evident charts or tables, no strings of `·` separators.
- **No gratuitous gamification:** No confetti, streak shaming, points or celebratory banners unless explicitly requested.
- **Contrast:** At least 4.5:1 for normal text and 3:1 for large text, icons and control borders, in every theme the app has.

Before finishing UI work:

- Confirm no new hardcoded colors, arbitrary spacing or mixed-era APIs.
- Confirm empty, loading, error, offline (mobile) and long-text states exist.
- Confirm icon-only controls have accessibility labels and targets meet the platform minimum.
- Report which states and breakpoints you could not verify visually.

<!-- /ui-rules:shared -->

<!-- ui-rules:android -->

## Android UI rules

- **Native navigation:** Use a navigation bar (3–5 destinations) and this repo's Compose navigation. NEVER put a web-style top-left logo on every screen, hide primary routes in a hamburger menu, or show tutorial tooltips on first tap.
- **Platform fidelity:** Use bottom sheets for mid-flow choices, not top-anchored web modals. Never swallow or block system back, predictive back included.
- **Safe areas and gestures:** Draw edge to edge and respect the system bar, cutout and gesture insets on every scroll container and sticky bar. Inset horizontal carousels and sliders, or yield at the edges, so they do not hijack the back gesture.
- **Ergonomics and targets:** Minimum touch target **48×48 dp**; the drawn icon may be smaller. Keep primary actions in the lower thumb zone. Never put a destructive action where the thumb rests, or a primary action in an unreachable top corner.
- **Font scale:** Use `sp` for text, never fixed heights that clip it at 200% font scale. Use lazy lists for long content, not a `Column` over unbounded lists. Verify the keyboard never covers the focused input or the submit button.
- **True dark mode:** Do NOT invert the light palette. Use stepped dark gray surfaces, not pure `#000` everywhere, and lower accent saturation.
- **Offline states:** Never answer a dropped connection with a generic "Something went wrong". Show an offline indicator, keep cached content, and offer an explicit retry.
- **Single framework era:** Match the repo's API generation. NEVER mix deprecated and current patterns, such as `LiveData` with `StateFlow`, or Material 2 with Material 3 components.

<!-- /ui-rules:android -->

## Handoff

Any laptop or session must be able to continue from GitHub alone. Nothing may depend on resuming an old
chat.

**When you start:** run `git fetch`, read [docs/HANDOFF.md](docs/HANDOFF.md), then look for work that is not
on `main` yet: `gh pr list` (drafts are included) and
`git branch -r --sort=-committerdate | head`. For work on a branch, that branch's `docs/HANDOFF.md` is newer
than the one on `main`. With access to the private documents, `git -C ../docs pull` as well: the longer
handoff and the list of every task are there.

**While you work:**

- Push your branch after each finished step, and update `docs/HANDOFF.md` in the same push. Do not leave it
  for the end: a session can stop without warning.
- Open a draft pull request at the first push, so the next session finds the branch.
- You may push your own feature branch and open its draft pull request without asking (owner, 2026-12-29).
  That covers nothing else: never force-push, never push to `main`, and ask before you merge, release or
  deploy.
- Unfinished work is pushed too. Say in the handoff what is unfinished and which tests did not run.
- This repository is public: no secrets, personal details or private infrastructure.

**Parity with iOS:** every stage plan has a list of what the iOS app does, in its section 8. Tick a box only
when a named test asserts it, or a side-by-side check with the iPhone passed, and write down which. A change
to the iOS app that someone would notice adds a box or opens one again. Compare with `main` of `norviq-ios`
before you call a stage done.

## Modules

| Module | What is in it |
| --- | --- |
| `:app` | The app itself: start, session, tabs, the two hubs, the debug menu |
| `:core:model` | JSON: the envelope, errors, and the serializers of dates, decimals and IDs |
| `:core:common` | Plain Kotlin that others need: environments, language, money and dates as text, clock, dispatchers |
| `:core:domain` | Rules of the app in plain Kotlin: what the sign-in and sign-up forms take |
| `:core:network` | OkHttp and Retrofit, the headers, refreshing the session, trying again |
| `:core:datastore` | Settings, the flags of onboarding, the app lock and a sign-in under way with a provider. Encrypted by the Keystore: the session and the security code |
| `:core:data` | The calls to the API and what the screens ask of them, sign-in so far. A test of an API runs on the app's own HTTP client: `HttpStack`, in the test fixtures of `:core:network` |
| `:core:analytics` | Analytics and crash reports, and what is kept from them |
| `:core:designsystem` | Theme and components |
| `:core:ui` | The texts, the building blocks of sign-in and onboarding, and the slots that later stages fill |
| `:core:navigation` | Tabs, destinations, and where a request leads |
| `:tools:detekt-rules` | Our own detekt rules |
| `build-logic` | The convention plugins: every gate is set up here |

`:core:common`, `:core:domain` and `:core:model` are plain JVM modules. A `:feature:<area>` holds the screens and
view models of one area; there is none yet.

## Dead code of iOS, not to port

`ExpensesSyncManager` and the `Local*` offline expense models, `PrivacyWelcomeScreen`,
`PreLoginPaywallScreen`, `BudgetCategoryDetailsScreen`, `AIInfoView`, `AIModelIntegrationsInfoSheet`,
`WatchlistCSVImportSheet`, `WhyMovedCard`, the 3D Vig, friends from Facebook. Each stage plan lists what
else it found.
