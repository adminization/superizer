# Changelog

Versions are the library's; `contractVersion` is separate and moves only when the app contract
changes incompatibly. A release that bumps one does not automatically bump the other.

## 0.14.0

- A start app: `startApp(id)` in the builder. A start with no link and no session to restore opens it
  instead of Home; closing an app nothing opened leads to it; back on its first screen leaves the host.
  For a host that is one app and its helpers (OpenPost and its editors).
- Back to the opener as it was. `navigation.openApp` keeps the opener's config and `saveState()`;
  `navigation.close()` and back on the opened app's first screen reopen it there, not from scratch —
  what `NavigationService` always promised. The way back survives a restart (kept under
  `host.openers`); going Home, a tile or a link forgets it. New on `Superizer`: `startApp`,
  `openerOf`, `returnFrom`, `forgetOpeners` (defaults for other implementations).
- wasm: browser back. While anything on the page claims back, the shell keeps one history entry and
  answers `popstate`, so the browser's back button does what the app's arrow does.
- `updates`: the Settings section has its own inset — Settings draws a host section's group bare, and
  the 0.13.0 section touched the card's edges.
- The contract is unchanged: apps see only the promised behaviour of `close()`.

## 0.13.0

- A new artifact, `cx.m42.superizer:updates`: self-update from GitHub Releases for a host's Android
  build published outside a store — the feed (`GithubReleases`, tested on desktop), the Android
  implementation (`AndroidAppUpdates`: download, verify size/SHA-256/package/versionCode/signing
  key, `PackageInstaller`), a Settings section and an overlay with the offer and the progress, and
  its own strings (en, ru, es). Hosts only; nothing else changes and no host has to take it.
  The library's manifest is empty on purpose — the host declares the permission and the two
  receivers in its non-store build (05 §Updates).

## 0.12.0

- Home opens with a "Recent" row («Недавние»): the last four public apps the person opened, newest
  first, as small tiles above the groups — whether or not they are on Home. A tap opens; there is
  no long press, because nothing there was a choice to take back.
- Public means listed to anyone and not behind the lock: hidden, secret and protected apps
  (`AppProtection.sensitive`, or switched on in Settings) never get in, and one put behind the lock
  later drops out of the row. Resetting an app forgets it.
- `Superizer.recent` (newest first, a default of none for other implementations); the host keeps
  the last eight under `host.recent`, not in the backup. `HomeScreen(recent = …)`: source-compatible, but the JVM signature changed, so
  a host calling `HomeScreen` directly recompiles.
- The contract is unchanged: apps see none of it.

## 0.11.0

An adaptive shell and the page kit to fill it: phone, tablet and desktop from one menu. No contract
change; the ABI only grows, and a host that does not ask for the new layout, the accent or the
reopening gets the shell it had — checked against the whole suite, Settings included. Naming: the
kit's package grew (`Page`, `Panel`, `Dialog`, `Menu`, `Chip`, `Tone`…); a star import of it next to
another star import with the same names is ambiguous — import by name.

- `ui-kit`, the window: `WindowClass` (`Compact` < 600 dp ≤ `Medium` < 1000 dp ≤ `Expanded`, by the
  width given, never the platform), `LocalWindowClass`, `WindowClassProvider`, `byWindow(…)`.
- `ui-kit`, the accent: `KitAccent` (Graphite — the look so far — Violet, Blue, Green, Orange, Pink),
  `KitPalette` (`canvas`, `sidebar`, `brand`, `onBrand`, `brandSoft`, `onBrandSoft`, `brandBorder`,
  `chart`) as `Kit.palette`, `kitPalette(accent, dark)`, `KitColors.withAccent(accent)` and a
  `KitTheme(dark, accent, …)` form. `KitTextStyles` (`caption`, `overline`, `label`, `number`,
  `metric`, `display`, `monoSmall`) as `Kit.textStyles`. `Tone` with `color()`, `textColor()`,
  `softColor()`; `Modifier.kitClickable(…)`.
- `ui-kit`, pages: `Page`/`PageWidth`, `PageHeader`/`Crumb`, `SectionTitle`, `Panel`, `Grid`,
  `DataTable`/`TableColumn`, `ActionBar`; `Chip`, `LineTabs`, `ChoiceTile`, `StepIndicator`,
  `QtyStepper`; `StatusDot`, `StatusBadge`, `Pill`; `IconTile`, `NameMark`, `Kbd`, `CopyValue`,
  `FactRow`, `EmptyState`, `Notice`, `Stat`, `Terminal`; `Sparkline`, `BarChart`, `Ring`, `Meter`,
  `ShareBar`, `meterTone`; overlays `Modal`, `Dialog`, `DialogActions`, `ConfirmDialog`, `SideSheet`,
  `Menu`/`MenuItem`/`MenuSeparator`/`MenuLabel`, `Select`/`SelectOption`, `ToastState`/`ToastHost`.
  Overlays are `Popup`s, the same on all four platforms; a dialog and a select become bottom sheets on
  `Compact`.
- `ui-kit`, `AppSections`/`SectionItem`: navigation *inside* one app — a bottom bar on a phone, tabs
  under the `PageHeader` in a wider window (the header draws them). The host's navigation stays the host's.
- `core`: `AppInstance.layout: StateFlow<AppLayout>` — `AppWidth.Capped` (default, the phone's
  column) or `Adaptive` (the whole width), and `upTitle`, where the app's own back leads.
  `AppSetupContext.badge(StateFlow<String?>)` — a mark beside the app in the menu, kept while it is
  closed; `AppHandler.badges`. Secret apps get none.
- `core`: `HostScreen.wide` — a host screen that lays out its own column gets the whole pane instead of
  the 480 dp one (a sign-in flow with the brand beside the form on a desktop). Default `false`.
- `core`: with `reopenLastApp()` the app open at the last stop comes back on start however long ago
  that was, its saved state only within a day. Without it, as before: a day-old session is dropped.
  An app closed back to Home leaves nothing either way, so Home opens.
- `core`/`host`: the accent is a setting — `HostSettingsPort.accent` / `chooseAccent(id)` /
  `offersAccent` (defaults, so other implementations compile), stored under `HostKeys.ACCENT`.
  `Superizer.build { accent("violet") }` sets the host's starting accent and offers the «Акцентный
  цвет» / Accent colour picker in Settings; a host that does not call it has neither.
- `core`/`host`: `AppHandler.reopenAfterExpiry`, `Superizer.build { reopenLastApp() }`.
- `ui`: `SuperizerShell(superizer, modifier, swipeBack, layout, typography)` and `ShellLayout`
  (`Drawer`, the default, or `Adaptive`). Adaptive: the drawer on `Compact`; on `Medium` a rail
  (the context's mark, the apps as icons, settings at the foot); on `Expanded` a sidebar (the context
  switcher, the apps with icons, `category` groups and badges, the footer); the drawer of a phone lists
  the same items with icons and marks. An `Adaptive` app is not capped at 480 dp and, on `Medium` and
  `Expanded`, heads its own page — the shell draws no bar over it, its `PageHeader` shows crumbs. The
  content's `LocalWindowClass` is the class of the area the app gets (a capped app is `Compact`).
- `ui`: `HostTheme(mode, accent, typography)` — the host's font reaches inside the apps now, which
  the first form never let it do. `AppIconGlyph` knows `AppIcon.Named("home")`.

## 0.10.0

A component kit, and the old widgets deprecated in its favour. No contract change, and the ABI of
the existing modules only grows: nothing that compiled against 0.9.0 stops compiling, it warns.

- New module `ui-kit` (`cx.m42.superizer:ui-kit`, package `cx.m42.superizer.kit`): shadcn/ui-style
  components on `compose.foundation` alone, with a light and a dark theme (`KitTheme`, `Kit.colors`,
  `Kit.typography`, `Kit.spacing`, `Kit.shapes`) and Lucide icons. `Text`, `Icon`, `Button`,
  `IconButton`, `Card`, `Badge`, `Alert`, `Input`, `Field`, `Switch`, `Checkbox`, `ItemGroup`, `Item`,
  `SwitchItem`, `ChoiceItem`, `ItemSeparator`, `Tabs`, `Avatar`, `Separator`, `Progress`, `Spinner`,
  `Skeleton`. It depends on nothing of Superizer's; `ui` exports it.
- Deprecated, unchanged: `AppButton`, `ButtonVariant`, `ButtonSize`, `IconButton`, `AppTextField`,
  `Section`, `ChoiceRow`, `ToggleRow`, `Switch`, `Divider`, `RowDivider`, `Monogram`, the glyphs
  (`BurgerIcon` … `CurrencyIcon`) and `IconSize`. Each deprecation names its replacement, and where the
  call maps one to one the IDE offers it as a quick fix; 06 has the whole table ("Moving to ui-kit").
  They are removed in a later major release.
- `ButtonVariant.toKit()` and `ButtonSize.toKit()`, themselves deprecated: the bridge `AppButton`'s
  quick fix goes through so a button keeps its variant.
- Not deprecated: `AppTheme`/`Tokens`, `AppScaffold`, `MenuEntry`, the shell, the host screens,
  `AppIconGlyph`.
- The shell, the host screens, the scaffold's top bar and the bench apps are drawn with the kit now.
  What a person sees moves a little: buttons are 48 dp (`ButtonSize.Lg`) instead of 60, a group's
  rows sit in a bordered card, the menu and back buttons and the glyphs in the menu are Lucide's, and
  the confirm-to-close dialog's destructive button is filled red. Every `testTag` stays where it was.
- `hostDrawsBack` (`ui.platform`): true inside an open app whose host draws the back arrow, so an app
  draws its own «Back» only where there is none.
- `IconButton` has a second form with a content slot, for a glyph that is not an `ImageVector` (an
  app's `AppIconGlyph`); the slot draws in `LocalContentColor`.
- A dark theme, chosen in Settings («Оформление» / Appearance: System, Light, Dark; System is the
  default and follows the device). `HostSettingsPort.theme` / `chooseTheme(ThemeMode)`, stored under
  `HostKeys.THEME` (`host.theme`); both have defaults, so another implementation still compiles.
  `DarkTokens` is the dark `Tokens`; `HostTheme(mode)` gives both `AppTheme` and the kit the chosen set
  and tells the window: iOS's `overrideUserInterfaceStyle` (status bar, keyboard, system sheets),
  Android's bar glyphs. The shell wraps itself in it; a host drawing a screen of its own outside the
  shell wraps that in it too. An app that reads its colours from `AppTheme` or `Kit.colors` needs
  nothing.

## 0.9.0

Local reminders: a notification the phone shows by itself at a time the app names, with no server and no push token
(Unitool's fasting app, `.ai-notes/fasting`). An optional service (D19), bound per app; no contract change, the ABI
only grows.

- `Reminders` (`reminders`), `PendingReminder`: `permission`, `enable`, `schedule(id, at, title, body)`, `cancel`,
  `pending`. The same id replaces; ids are namespaced by app id. Nothing is kept while notifications are off.
- iOS: `UNUserNotificationCenter` with a time-interval trigger; a tap reaches `deliverTap` like a push.
- Android: `AlarmManager.setAndAllowWhileIdle` (no `SCHEDULE_EXACT_ALARM`, so minutes late in Doze), a list in the
  host's own preferences, `ReminderReceiver` that draws them in a «Reminders» channel and re-arms them after
  `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`. New in the library's manifest: `RECEIVE_BOOT_COMPLETED`. The icon is the
  host's `cx.m42.superizer.notification_icon` meta-data, else its launcher icon.
- The notification question is asked without push: on Android without fetching an FCM token, on iOS without
  registering for remote notifications — so push-opt-in (D418) holds for an app that only sets reminders.
  `PushTransport` asks through the same code, unchanged in behaviour.
- `testing`: `FakeReminders`.

Also first released here (16ce162, whose own publish stopped on the flaky
`LockShellTest.leftAloneTheUnlockedAppIsClosedAndTheNextLookAsksAgain`): contexts in groups —
`HostContext.parent`, `HostContext.status` (`ContextStatus`), `ContextPort.addScreens`, and the sheet opens scrolled
to the context in force.

## 0.8.2

Files for apps: a folder of each app's own that the person sees, files over HTTP as bytes, and the camera behind
Activate. Three optional services (D19), each offered by the builder unless the host registered its own. No contract
change and only additions to the ABI: an app asks with `runtime.service(Key)` and draws nothing where the answer is
null, so it runs on an older host as before. The English app's reader (app-learn `apps/books`) needs them to download
books.

- `AppFolder` (`app-folder`) and `FolderFile`: `<root>/<app id>`, flat, created on the first write, written whole. On
  desktop `<documents>/<host name>` (`XDG_DOCUMENTS_DIR` on Linux), on iOS the host's Documents, on Android its external
  files dir; none on the web. `SuperizerBuilder.appFolders(root)` moves them, `appFolders(null)` turns them off.
  On iOS the person reaches the folder in Files only when the host's `Info.plist` sets `UIFileSharingEnabled` and
  `LSSupportsOpeningDocumentsInPlace` (05).
- `FileDownloader` (`file-downloader`) and `DownloadTooLarge`: a GET for bytes with a limit the app names, two minutes
  for the whole of it. `host` has `KtorFileDownloader`, registered on the host's own client; a host that substitutes
  `network(…)` gets none, as before it reached nothing.
- `QrScanner` (`qr-scanner`): what `qrScanner { … }` set for Activate, now offered to apps too.
- `testing`: `FakeAppFolder`, `FakeDownloader`, `FakeQrScanner`.

## 0.8.1

`AppChrome.fullscreen`: an app can have the whole screen, edge to edge — no top bar, no drawer or its
swipe, no width cap, no padding for the safe area. `AppScaffold` takes the same flag. The lock curtain
and the error screen keep the frame. No contract change: a host that predates it draws its ordinary
frame around the app. Source-compatible, but `AppChrome` and `AppScaffold` changed signature, so a
module built against an earlier version has to be rebuilt.

## 0.8.0

Back walks an app's own screens. The arrow in the top bar closed the app from any depth, whatever
`chrome.canGoBack` said, and on desktop and iOS no in-app back existed at all. No contract change.

- The arrow now goes to the innermost enabled `SystemBackHandler` inside `Content()`, on every
  platform, and closes the app only when nothing there claims back.
- `SuperizerShell(superizer, swipeBack = true)`: a swipe from the right edge does the same step, but
  never closes the app. Off by default. The screen shrinks as it does for the drawer, over a picture
  of the one below, taken when the app stepped forward; an app says how deep it is with
  `ScreenSteps(count)`. Without that, and for secret and secure-window apps, it uncovers the backdrop.
- `AppInstance.canSaveBeforeClose` and `saveBeforeClose()`: the dialog after a veto can offer to save.
- Switching context now asks the app's `onCloseRequested` too, from the drawer. The app still stays
  for the way back when it agrees. A host switching on its own, by a hotkey, is not asked about.

Contexts: what the whole host is pointed at — a server, an account — and a switcher for them at the
top of the drawer, the way ChatGPT lists workspaces and GitHub lists accounts (RestoApp D6). No
contract change: apps do not see contexts. A host that sets none has one context, the whole app,
and its drawer and Home are exactly what they were.

- `HostContext(id, title, subtitle)` and `ContextPort`: the list, the one in force, `switchTo(id)`,
  `previous()`, the sheet's title, and an optional `addScreen` and `manageScreen`.
  `ContextPort.Single` is the default; `Superizer.contexts` returns it unless the host set one.
- `SuperizerBuilder.contexts(port)`.
- The shell: with more than one context, or one and an `addScreen`, the drawer's "Menu" title gives
  way to a row with the current context — a monogram, its name, its subtitle. A tap opens a sheet
  from the bottom: every context with a tick on the current one, then "+" (`addScreen`) and the
  manage row (`manageScreen`), each opened in the shell's frame like any `HostScreen`. A long press
  on the row goes straight to `previous()`. Back, Escape and a tap on the scrim close the sheet.
  Home is titled with the current context and its subtitle.
- What switching means is the host's: the library hands it the id and closes the drawer.
- `AppScaffold(header = …)`: a slot that takes the place of the drawer's "Menu" title. Null, the
  default, keeps the title.
- `Monogram(title, size)` in `ui.components`: one or two letters of a name on a square in the
  chrome's colour.
- `AppContractTest.provideServices(runtime)`: the TCK declared the services of `manifest.requires`
  but put nothing behind them, so an app that calls `require(key)` in `launch` could not pass it at
  all. A test now hands its fakes there; offering a key the manifest does not require fails.

## 0.7.1

A secret app is let back in only through the lock (Unitool notes secret-return, D620–D623). No
contract change: the manifest is the same, only the host behaves differently.

- A secret app open is held as a held secret is, from launch to close, whatever its policy. Coming
  in by code asks nothing more than before; leaving it — another app, a dark screen, however short
  the trip — puts the curtain up, and the device's sheet takes it down with the app as it was.
  `SecretHold.outside` still keeps the app's own picker from counting as leaving.
- On a device with nothing to lock with, a secret app is closed as the host leaves, and the shell
  goes Home.
- Idle still closes a secret app rather than curtaining it, unless it holds something of its own
  through `SecretHold`.
- `SuperizerBuilder.secretBackgroundLimit` is deprecated and does nothing: there is no five-minute
  window any more.

## 0.7.0 — contract 6

A lock that comes only with a secret on screen (Unitool notes cr-restore, D598). Contract 6
because an older host could not even decode the new policy.

### The contract (`core`)

- `LockPolicy.WhileHolding`: no lock to come in; the lock for as long as the app says it holds a
  secret. Needs `minHostContract = 6`. Settings has no row for it — the app decides, not the person.
- `SecretHold`, a caller-bound optional service (`secret-hold`), offered by every host of contract
  6. `holding(true)` as soon as the app has something to protect, `holding(false)` once it has
  wiped it. `outside { … }` runs a picker or a "Save as" with the lock deaf to the app leaving and
  coming back, and with no idle clock; the screen going off still locks.
- `LockState.holding`, `present` and `away`. `covers(id)` is false for an app in `present`: it
  started holding with the person in front, and nothing has closed the lock since.

### The host

- Holding with the app in front asks nothing. From then on idle (`idleLimit`) puts the curtain up
  instead of closing the app, leaving the app locks at once whatever the grace, and the screen
  going off locks as ever. The device's sheet takes the curtain down, and the app is as it was —
  state kept in the instance, since `Content()` is not composed under the curtain.
- An app that closes, however it closes, lets go of what it held.
- On a device with nothing to lock with, a held secret is closed rather than kept: when idle, and
  when the host goes to the background.

## 0.6.1

- An idle secret app, or one behind the device's lock, is closed: a minute after the last press in
  the shell it goes away, the lock closes with it, and the shell goes Home, so the next look asks
  again. Paused while the device's sheet is up and in the background, where the grace and the
  secret background limit already decide. `SuperizerBuilder.idleLimit(millis)` changes the minute;
  zero turns it off.
- `Superizer.activity()`: the shell calls it on every press and scroll anywhere in its frame, the
  drawer included. Watched on the way down and never consumed. A no-op by default.
- iOS: the lock's sheet takes Face ID or Touch ID only, with no "Enter Passcode" on it, whenever
  one is enrolled; the passcode only on a phone with neither. Too many failed faces end in "locked
  out" until the phone is unlocked at the lock screen. Still a curtain, not a key: whoever has the
  passcode can enrol a face in Settings.
- The contract is unchanged: apps see none of it.

## 0.6.0 — contract 5

Push only for the apps that take it, and only once the person uses one (Unitool notes
push-opt-in, D417–D430). Contract 5 because an older host would mint a token at start and never
ask the question an app that draws notifications counts on.

### The contract (`core`)

- `AppManifest.push: PushUse` — `None` (default), `Silent` (data only, never draws, needs no
  permission), `Alerts` (visible notifications). Anything but `None` needs `minHostContract = 5`;
  `pushTopics` need `push` other than `None`; a secret app takes none. `AppRegistry.pushUse(id)`.
- `PushPort` on `Superizer.push`: `used` (push apps the person has started using), `permission`
  (`PushPermission`: `Granted`, `Off`, `Blocked`, `Unavailable`), `device` (`PushDeviceStatus`
  for the Service Menu) and `enable()`. Defaults to `PushPort.None`.
- `runtime.push.requestPermission()` answers false, with a warning, for an app that is not `Alerts`.

### The host

- Nothing about push happens at start any more. An app enters `used` when it is added from the
  catalog, first opened (a tile, the catalog, a link, a hidden app's first visit) or restored from a
  backup — not when an activation reveals it. Then, and only then, the host wakes FCM
  (`PushTransport.activate()`), hands its topics to the transport, and for an `Alerts` app asks the
  system's question straight away — no sheet of its own, no "not now". Taking the app off Home
  unsubscribes its topics at the transport and keeps them in the store.
- `PushTransport.activate()`, `permission()`, `openSettings()`; `PushControl` /
  `PlatformPushControl` so the gate can be tested. Android no longer fetches a token in `init`; an
  app sets `firebase_messaging_auto_init_enabled = false` in its manifest. iOS: `IosMessaging.activate()`
  (new, the Swift bridge sets `isAutoInitEnabled`), and the APNs registration moved from the app
  delegate into `activate()` — the app ships with `FirebaseMessagingAutoInitEnabled = NO`.
- `SuperizerBuilder.pushServer(baseUrl)`: `DeviceRegistrar` registers this device with the Unitool
  server (POST `/api/unitool/v1/devices` with the SHA-256 of a `ds_…` secret born and sealed here,
  PUT `/devices/me` on every start and on a new token or set of apps, POST again on 401) and sends
  `apps`, the push apps in use. The last one gone is one PUT with `apps: []`; the row stays.
  Without a server it logs, as before.
- `PushRouter`: data for an app nobody uses is dropped as `NotUsed` (a tap still opens it); a
  `Silent` app never draws, whatever the payload says.
- `HostKeys.PUSH_USED`, `HostKeys.PUSH_DEVICE`; neither is backed up.

### The shell (`ui`)

- Settings: "Notifications", a line per push app in use and one button — the system's question
  while it can be asked, the phone's settings once it cannot. Absent where there is no push.
- Service Menu: "Push device" — the `d_…` id, the token's head, permission, apps in use and what
  the server last accepted.

### The bench app

- `push = PushUse.Alerts`, `minHostContract = 5`: its first visit is how a phone gets a token and a
  row on the server to test against.

## 0.5.1

- `ActivateBanner`, `SuperizerBuilder.activateBanner` and `Superizer.activateBanners`: a block of
  the host's above the promo code on Activate, the fourth slot after `HostSection`, `HostScreen`
  and `HomeBanner`. Unitool's Premium offer is the first. A screen the banner opens comes back to
  Activate. The contract is unchanged, because apps never see the slot.
- `ActivateEntry` and `SuperizerBuilder.activateEntry`: the host's own icon and title for Activate,
  used for the drawer button and the bar. Without one, Activate keeps the QR glyph and "Activate".
  Unitool calls it Premium, with a star.
- `StarIcon`, and `AppIcon.Named("star")` in the glyph pack.
- Activate with a banner above it shows the promo code and the QR field folded behind one "Have a
  promo code?" link (`activate:have-code`). A tap opens them for the rest of the visit.
  `HostStrings.activateHaveCode`.

## 0.5.0 — contract 4

Secret apps (Unitool notes idea/09, D248–D262): an app only a promo code opens, for one visit, and
that no screen of the host lists. Contract 4 because an older host would let a QR code unlock one
onto Home.

### The contract (`core`)

- `AppMetadata.secret`. Must come with `hidden = true` and `minHostContract = 4`, and with no deep
  links and no push topics — the registry turns any other combination away.
- `AppRegistry.isSecret(id)`, and `SuperizerApp.listed(unlocked)`: whether a person may see an app
  anywhere. `AppRegistry.visible` never returns a secret app.
- `AppHandler` writes no session snapshot for a secret app, takes no Settings block from it, and
  a `ctx.listener` hears no other app's secret events.
- `ActivationPort.canScan` / `scan()`, with defaults: the camera behind the Activate screen.

### The host

- The only door is `fromPromo`. It hands out the activation once, and `apply` opens the app only
  for that very object. The app is never unlocked and never lands on Home. `fromQr`, `activate`
  links, `app/<id>` links, pushes and `openApp` answer `UnknownApp`, as for an id that does not
  exist.
- On start, a secret app's old unlock and Home tile are forgotten (a build that turned a hidden
  app secret).
- Back after `secretBackgroundLimit` (default 5 minutes) in the background with a secret app open:
  it is closed and the shell goes Home.
- Kept out of `runtime.apps`, other apps' `runtime.events`, the backup preview, plan and report,
  and the Storage & security report. Its data still goes into the backup and comes back with any
  restore. In a release build it is also kept out of the Service Menu's events and log.
- `SuperizerBuilder.qrScanner { … }` and `secretBackgroundLimit(millis)`.
- `ActivationResult.OpenHostScreen(id)`, `SuperizerBuilder.hostScreen(screen)` and
  `Superizer.codeScreens`: a host screen nothing lists — not Settings, not the menu — that only a
  promo code opens. The Activate screen shows it with back to Home. A code for an id the host never
  registered is answered as an unknown code. (Unitool moves SSH keys out of Settings this way, behind
  the exact code `[ssh-keys]`.)
- `HashedPromoCodes(salt, table)`: the promo table with SHA-256 hashes of the codes as keys
  (`HashedPromoCodes.hash(salt, code)`), so a build carries none that `strings` would print. A host
  command goes in the same table, which takes the Service Menu's code out of `serviceCode(…)`'s
  plain string. SHA-256 is by hand in `commonMain`, checked against the standard vectors.
- `PromoCode`: one comparison rule for both tables. A code in brackets — `{ssh-keys}`,
  `[ssh-keys]` — matches only as written, with the surrounding spaces ignored. Any other code is
  normalised as before. A bracketed input that matches no exact row is also tried normalised, so
  `[SCI]` still finds `SCI`.

### The shell (`ui`)

- The Activate screen gets a "Scan a QR code" button when the host has a camera. The text goes
  through `fromQr` straight away. The promo field no longer teaches the keyboard.
- `RecentsPreview(hidden)`: keeps the screen out of the recents thumbnail without refusing
  screenshots — `setRecentsScreenshotEnabled(false)` on Android 13+, the privacy cover on iOS.
  `AppContainer` uses it for a secret app.
- Settings show neither the block nor the lock row of an app the person cannot see — this also
  covers a hidden app that is not yet unlocked. A release Service Menu does not list secret apps.

### Apps

- `SecretTestApp` (`secret-test`, code `SECRET-2026`) next to the bench app: a visit counter and
  a list of where you will not find it.

## 0.4.1 — contract 3

The person chooses where an SSH key lives (Unitool notes ssh-new 09, D237–D244). Contract 3 is
unchanged: the additions have defaults and only a host's own screens use them.

- `ImportOptions.level`: the level for an imported or generated key — 1 in the chip, 2 sealed by a
  key from it, 3 under the key's passphrase. Null takes the best the device offers, as before; a
  level the device or the key cannot have is `ImportOutcome.Failed("level.unavailable")`.
- `ImportOptions.biometricOnly`, `SshKeyInfo.biometricOnly`, `KeyringDevice.strongBiometric`: a key
  in the chip that only a strong biometric opens — a fingerprint on Android, Face ID or Touch ID on
  iOS; not the screen lock's PIN or passcode — and that a new enrolment makes unusable (D245, D246).
  Without such a biometric, `Failed("biometric.unavailable")`.
- `SshKeyInfo.passphraseKept`: a level-2 key whose own passphrase is asked for too. A host can now
  tell a key in the chip with a lock of its own from one only the screen lock guards (D247).
- Three catalogue codes: `key.level3.chip-available` (Info) — a level-3 key on a device with a chip,
  told apart from one on a device without; `key.no-second-lock` (Attention) — a key in the chip
  with neither a biometric nor its passphrase, which whoever unlocks the device can use;
  `key.biometric-only` (Ok).

## 0.4.0 — contract 3

Contracts for a host that keeps secrets, SSH keys and backups — and says honestly how (Unitool
notes ssh-new 05–07, D171–D184). The library gets the interfaces, the data and the mechanics that
work through them; it gets no cryptography, no platform code and no words for a person. Every
implementation is the host's.

### The contract (`core`)

- `AppRuntime.secrets`: a `StorageService` whose values the host seals before writing them, under
  `secret.<id>.`. `get` throws `SecretsUnavailableException` when a value is there and cannot be
  opened now — never null, which would read as "nothing stored". `set` throws when the host cannot
  seal, and has then written nothing.
- `AppRuntime.diagnostics.findings`: this app's secrets and the host-wide findings, as codes.
- `AppManifest.backup: BackupPolicy` — `All` (default), `None`, `Except(keys)`. Anything but `All`
  needs `minHostContract = 3`; the registry turns a contract-2 manifest with one away.
- `secrets`: `SecretVault` (moved from Unitool unchanged, plus `opensSilently`, default true),
  `SecretsPort` (`Superizer.secrets`: the vault, `reseal`, `counts`).
- `backup`: `HostBackupCipher`, `BackupPort` (`Superizer.backup`), `BackupBundle` and friends.
- `ssh`: `SshKeyring` (for apps: SSHSIG under a namespace, age decryption), `SshKeyAdmin` (the
  host's screens only), `SshAgent` (the ssh-agent protocol), and their data — `KeyId`,
  `SshKeyInfo`, `KeyStorage` (three levels), `KeyringDevice`, `Inspection`, `ImportOutcome`,
  `SshOutcome`, `Grant`, `UseRecord`, `MIN_PASSPHRASE = 12`. No type can hold a private key.
- `diagnostics`: `StorageDiagnostics` (`Superizer.storage`), `DiagnosticsSource`,
  `SelfTestRunner`, `DiagnosticsStrings`, the report types, and the catalogue — `DiagnosticsCode`
  (finding codes with their status and actions) and `SelfTestCode`, enums so that a host's words
  table is checked for completeness by the compiler.
- `FilePicker` (optional service `file-picker`) and `PickedFile`.
- `HostSection`, `HostScreen`, `HomeBanner`: slots for the host's own screens; and
  `Superizer.hostSections`, `Superizer.homeBanners`.

### The host (`host`)

- `HostSecrets`: seals with the vault the builder was given, or writes `plain:` when there is none;
  `reseal` moves every secret to another vault all or nothing. Reset (D35) erases secrets too.
- `DiagnosticsHub`: the host's own findings (`vault.missing`, the heartbeat, each app's secrets
  sealed or plain, the last backup, the last self-test) plus every registered source; the
  self-test once per install and per new host version; `exportText()` in English. The heartbeat
  never opens a vault that would have to ask.
- `HostBackup`: walks `app.<id>.` and `secret.<id>.` without reading a format, honours each
  manifest's policy, opens secrets with the vault and seals them again with the next device's,
  and carries key names but never keys. A bundle already opened on a computer is read as is.
- `SuperizerBuilder`: `service(key) { caller -> }` (a service bound to the app that asks for it),
  `secretVault`, `backupCipher`, `backupKeys`, `diagnosticsSource`, `selfTest`, `hostSection`,
  `homeBanner`.

### The shell (`ui`)

- `ShellDestination.Host(screen, from)`: the shell's bar and back button around a host screen,
  `FLAG_SECURE` while `screen.secure`.
- Settings draws the host's sections after Protection and before the apps'
  (`settings:host:<id>`); Home draws the host's banners above the tiles.
- `LocalDiagnosticsStrings`, raw codes by default.

### Testing (`testing`)

- `FakeSecretVault`, `FakeSecrets` (`FakeAppRuntime.secrets`), `FakeAppDiagnostics`,
  `FakeStorageDiagnostics`, `FakeSshKeyring`, `FakeFilePicker`.
- `Canary` (masked, so a heap dump finds only the code under test's copies) and `LeakScanner`:
  raw, Base64 at every alignment in both alphabets, hex, UTF-16LE and every 16-byte window.

### The bench app

- Contract 3: a Secrets card and an SSH keyring card that signs under `test-app@superizer`.

## 0.3.0 — contract 2

Two things: iOS, and protected apps.

### iOS

Every published module now has `iosArm64` and `iosSimulatorArm64` targets. The klibs compile and
publish from any host, since Kotlin 2.4 cross-compiles Apple targets. Linking an app framework and
running the iOS tests need a Mac. `Platform.Ios` is new in contract 2.

- `host`:
  - `NSUserDefaults` in a suite of the host's own (`cx.m42.superizer.store`);
  - Ktor's Darwin engine;
  - `didEnterBackground`/`willEnterForeground` as the lifecycle, deliberately not resign-active;
  - `NWPathMonitor` for connectivity;
  - the Taptic Engine for haptics;
  - `NSLocale.preferredLanguages` for the language.
- The lock:
  - `LocalAuthentication` with `deviceOwnerAuthentication`, which is Face ID or Touch ID with the
    passcode as fallback;
  - "the phone locked" is `protectedDataWillBecomeUnavailable`;
  - a missing `NSFaceIDUsageDescription` crashes a debug build and disables the lock in a release.
- Push is FCM, as on Android. The Firebase iOS SDK lives in the app's Swift target. The app hands
  `PushTransport.messaging` (`IosMessaging`, for topics) in at launch, then calls
  `PushTransport.deliverToken` from its `MessagingDelegate`, plus `deliverTap` and `deliverMessage`.
  Without Firebase configured, push is inert.
- `ui`: `SecureWindow` puts a plain view over the window while the app is resigning active, so the
  app-switcher snapshot shows nothing, and keeps it there during screen recording, mirroring and
  AirPlay (`UIScreen.isCaptured`). iOS gives an app no way to refuse a screenshot, and this does not
  pretend to. `SystemBackHandler` is a no-op, since iOS has no system back.

### Protected apps

Protected apps: an app declares that its screen is its owner's business, and the host locks it
behind the device's own biometrics or screen lock (Unitool note 06, D127–D142). Contract 2, because
a contract-1 host has never heard of the declaration and would show such an app unlocked.

### The contract (`core`)

- `AppManifest.protection: AppProtection(lock, secureWindow)`, with `LockPolicy` `Off`,
  `OptionalOff`, `OptionalOn`, `Required`. The registry rejects a manifest that declares protection
  but asks for contract 1, so the mistake fails in the app's first test.
- `Superizer.lock: AppLockPort` and `LockState` — what the shell draws the curtain, the banner and
  the Settings section from. One unlock for the whole host, in memory only.
- `DeviceAuthenticator`, `AuthStrength`, `AuthAvailability`, `AuthOutcome` — the platform's "is this
  the owner?", implemented by the host. `AuthStrength.Strong` is in the contract already so that
  binding a vault key to authentication later needs no contract 3.
- `UserPresence` (optional service `user-presence`) — an app asks the person to confirm one action.
  True with no screen lock, because there is nothing to ask with and the banner already says so.
- A protected app's config never reaches an event (`AppConfig.Redacted` instead) or the session
  snapshot (empty instead); a rejected config's reason is not quoted. Its links lose their query in
  `RouteDiscarded`.

### The host (`host`)

- `AppLockController`: locks at once when the screen goes off, after the grace (a minute by
  default) away in another app, and on every process start. Lifecycle transitions while its own
  sheet is up are recorded, not acted on — the API 24–29 PIN screen is another activity — and
  judged when the sheet closes. Grace and the person's switches are stored under `host.lock`.
- `SuperizerBuilder.deviceAuthenticator(…)` and `.lockStrength(…)`. The default on Android is
  `BiometricPrompt` with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`; the host's activity must be a
  `FragmentActivity`, and a debug build crashes on the first frame if it is not. Desktop and the web
  have none and say so.
- `PlatformScreen` — `ACTION_SCREEN_OFF` and `PowerManager.isInteractive` on Android.
- New Android dependencies: `androidx.biometric:biometric:1.1.0`, `androidx.fragment:fragment` (api).

### The shell (`ui`)

- The curtain in the app container — the one place `Content()` is drawn, so every road onto the
  screen is covered by one branch. It asks once by itself, then offers a button; the bar shows the
  app's name, not its current title.
- The "not protected" banner over an app that wants a lock the device cannot give.
- `FLAG_SECURE` while a `secureWindow` app is on screen, curtain included (`SecureWindow`).
- Settings → Protection: grace, a switch per optional app, a line per required one, "Lock now". A
  change that weakens the lock asks first. A covered app's own Settings block is not drawn.
- `AppTextField(keyboardOptions)`, `ToggleRow(modifier, enabled)`.
- The link route filters nulls before `collectLatest`, so consuming a link no longer cancels the
  launch it was consumed for.

## 0.1.0 — contract 1

The first version. Everything below is contract 1, which means an app declaring
`minHostContract = 1` runs on any host built against this.

### The contract (`core`)

- `SuperizerApp<C>` — one registered app: a manifest, a config spec, `setup(ctx)`, `launch(...)`.
- `AppInstance` — one open screen: `onLaunch`, `saveState`/`restore`, `onBackground`/`onForeground`,
  `Content()`, `chrome`, `onCloseRequested`, `onClose`, `dispose`.
- `AppManifest` — one serializable object holding everything static a host may want before running a
  line of an app's code: id, version, `minHostContract`, metadata, `requires`, `deepLinks`,
  `pushTopics`, `networkHosts`. The registry validates it whole; the Service Menu shows it.
- `AppConfigSpec<C>` — JSON outside, typed inside. Missing keys keep the default; a *broken* payload
  is a failure with a reason, and only then is `fallbackToDefault` applied.
- `AppRuntime` / `InstanceRuntime` — two levels: app-level from enable to disable (push, listeners,
  background work), instance-level from launch to dispose (navigation, a scope that dies with the
  screen).
- `AppRegistry`, `AppHandler`, `SuperizerEvent` — explicit registration, one open app, and a state
  machine whose every step is an event.
- `Superizer` and its ports (`HostSettingsPort`, `ActivationPort`, `RoutePort`, `DiagnosticsPort`) —
  what the shell needs from a host, declared next to the contract so that `ui` never has to depend
  on `host` and apps therefore cannot reach it.
- `Superizer.home` / `addToHome` / `removeFromHome` — Home is a chosen, ordered set, not "everything
  visible". Events `AddedToHome`, `RemovedFromHome`, and `Locked` as the pair of `Unlocked`.

### The host (`host`)

Preferences, a namespaced storage service, a Ktor network service with a 15-second timeout and no
injected credentials, a tagged logger with a 500-line ring buffer, locale and haptics that respect
the host's own settings, a system clock, process lifecycle, connectivity, an optional-service
registry, QR and promo-code activation, an unlock store, a home store with the host's first-run
defaults (`SuperizerBuilder.home(...)`), a session snapshot store, deep links in four shapes, and
push routing on a transport that is a no-op everywhere. Unlocking a hidden app — by activation or
from the Service Menu — puts it on Home; locking or resetting it takes it off and closes it. A
session snapshot is restored without `force`, so a locked app does not come back through it.

### The shell (`ui`, `ui-theme`)

Design tokens as a value rather than an object, so a dark theme is a second value. Home (chosen
tiles, a long press removes one, a "+" tile leads to the catalog), All Apps (the catalog: a tap
adds to Home or takes off), the drawer, Settings with a section per app, Activate, the Service Menu,
the app container, the host's error screen, and the veto dialog. Content is capped at 480 dp and
centred.

### Distribution

Published to GitHub Packages as `cx.m42.superizer:{core,ui-theme,ui,host,testing}` (and
`cx.m42.superizer.apps:test-app` for the bench app), for Android, desktop and wasm.

The branch decides the channel and the registry decides the number, which is Adminizer's scheme
ported to Maven: `main`/`master` publishes the last release patch bumped, `next` and `alpha`
publish `-next.N` / `-alpha.N` on their own counters, and `commit` publishes
`-commit.<sha>`. `superizer.version` and `superizer.appsVersion` in `gradle.properties` are floors
— raise one by hand to start a new series — and `scripts/resolve-version.sh` does the rest.
Nothing is published that has not passed `verify` first.

### Known limitations

- **One open app at a time.** The snapshot mechanism makes a stack cheap to add later; it is not
  added.
- **No FCM.** `PushTransport` is an `expect object` with a no-op `actual` on every target. The
  router, the topic store, the Service Menu's simulator and the bench app's Push card all work
  against it, so adding Firebase is one `actual` file and a `google-services.json`.
- **No camera for QR.** The activation contract does not depend on one: a payload is a string, and
  where the string came from is the platform's problem.
- **An exception thrown inside `Content()` cannot be caught.** A throw in the instance's coroutine
  scope is handled — the session fails, the host does not — but Compose gives no way to intercept a
  composition that throws. `AppContractTest` composes `Content()` on the default config to catch the
  obvious case.
- **`binary-compatibility-validator` is not used.** It aborts root-script evaluation silently on
  Gradle 9.5; Kotlin 2.4's built-in ABI validation (`checkLegacyAbi` / `updateLegacyAbi`) does the
  same job and understands klibs.
