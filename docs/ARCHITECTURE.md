# Architecture

## Layers

```
:app  ->  :feature:<area>  ->  :core:*
```

A feature knows `core` and no other feature. `checkModuleBoundaries` fails when anything but `:app`
depends on a feature. What two features share goes down into `core`; what one of them opens in another
goes through `:core:navigation`. The modules are listed in [CLAUDE.md](../CLAUDE.md#modules). There is
no feature module yet, and no repository layer: the first stage that needs one adds it.

A module becomes what it is through its convention plugins, such as `norviq.android.library` or
`norviq.feature`. They also hang every gate on `check`, so a new module has all of them from the first
day.

## State

One screen, one `StateFlow` of one immutable class. The view model combines what it needs into it, and
the screen draws it. What the user does is a plain function of the view model, and what comes of it is a
new state. `MainViewModel` is the example:

```kotlin
val state: StateFlow<MainUiState> =
    combine(splashIsOver, session.current, session.reading, wayOut, settings.settings) { /* ... */ }
        .stateIn(viewModelScope, SharingStarted.Eagerly, /* ... */)

fun readAgain() = session.read()
```

- Nothing happens "once" beside the state. That something failed is a field, which a function of the
  view model clears.
- What the user has typed or chosen, and would miss after Android ended the process, is in
  `rememberSaveable` or `SavedStateHandle`. Never a password: both are written to the instance state,
  which Android keeps outside the app.
- View models of signed-in screens live as long as one session (`SessionScope`), so nobody finds what
  the last one left. Those of signed-out screens live until somebody signs in.
- A composable of a screen takes the state and functions, not the view model. So a test or a picture can
  draw any state.

## Navigation

`AppTab` has the five tabs, and `TabStacks` says what is open in each. It is a value: a change makes
another one.

**One destination, one name.** A screen that opens inside a tab is an entry of `AppDestination`, whoever
opens it. It has one title, and hubs and links use the same entry:

```kotlin
enum class AppDestination(@StringRes val title: Int) {
    GOALS(R.string.goals),
    // ...
}
```

**A request goes through `NavigationResolver`.** A link, a notification or a card does not know tabs. It
says what it wants, and one function says where that is, or null when it is switched off:

```kotlin
val target = NavigationResolver.target(NavigationRequest.Tax, groupsEnabled = true, socialEnabled = true)
// NavigationTarget(AppTab.PLAN, [AppDestination.TAX])
if (target != null) stacks = stacks.open(target)
```

So a screen that moves to another tab moves in one place.

## Network

`:core:network` has one OkHttp client for our API. It adds the headers and the session, refreshes the
session once for all calls that wait, repeats what is safe to repeat, and turns an answer that is no
success into an `ApiException`, whose `ApiError` says which. A service is a Retrofit interface. Its
answers come without the envelope around them.
