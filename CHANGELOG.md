# Changelog

All notable changes to Habayta. Versions follow the app's
`versionName`; each one has a matching [GitHub Release](https://github.com/DrummingBird1/NoveLauncher/releases).

---

**20.0 in other languages:** [עברית](docs/changelog/CHANGELOG.he.md) · [العربية](docs/changelog/CHANGELOG.ar.md) · [Deutsch](docs/changelog/CHANGELOG.de.md) · [Español](docs/changelog/CHANGELOG.es.md) · [Français](docs/changelog/CHANGELOG.fr.md) · [Русский](docs/changelog/CHANGELOG.ru.md)

## v20.0.0 — Habayta: a home screen you arrange

*Released 2026-12-27 · versionCode 16.*

NoveLauncher is now called **Habayta**. It is the same app, so it updates over the old one and keeps everything on it. New backups go to `Downloads/Habayta`; the ones in `Downloads/NoveLauncher` stay listed and are never removed.

### Added
- "Full motion" (Settings → Appearance): apps open from where you touched, folders grow open over a blurred background, and icons step aside under a dragged one. On for new installs, off after an update.
- A home layout of its own for a phone on its side and for an unfolded or large
  screen (home menu → Saved layouts → Other screens), and a choice to keep the
  launcher upright. Nothing changes until you set one.
- The Apps page can be sorted by use, name or install date. By name, a strip of
  letters scrolls fast through Hebrew, Latin, Cyrillic and Arabic names.
- Folders of your own on the Apps page, before the automatic ones, which can be
  turned off. The order and the folders are in the backup.
- Search finds app shortcuts ("New message") and quick actions: Wi-Fi, Bluetooth,
  flashlight, new alarm, new timer and battery saver. Shortcuts of hidden and
  locked apps are left out, and an action that opens a locked app asks for its code.
- Search finds the coming calendar events too, once you tap the row that offers it.
  They are read on the phone only, and a calendar app that is locked, hidden or in
  the Personal Zone keeps its events out of search.
- Rename any app and change its icon, from an icon pack or your own picture:
  long-press it and choose "Name and icon". Backups include it, except that one
  without a password leaves out the apps of a Personal Zone that has a PIN.
- Today's date on calendar icons, and icons in the system colours on Android 13
  and up. Both are off until you turn them on in Settings → Appearance.
- **Choose what each home screen gesture does**, in Settings → Gestures: open an
  app, a shortcut or a page, search, notifications, quick settings, turn the
  screen off and more. New gestures: swipe up or down with two fingers, pinch,
  and rotate. The ones you already use keep doing what they did.
- **A swipe up on an app's icon** can open another app or a shortcut. Long-press
  the icon to choose.
- **A free grid home screen.** Apps, folders, widgets, pinned shortcuts and the
  built-in blocks (clock, search, suggestions) go anywhere on it. Drag, resize
  and remove in edit mode; several pages; the grid size can be changed.
- **Folders you make yourself**, by dragging one app onto another, plus
  "Suggest folders", which proposes groups that you edit before they are made.
- **Battery, music, weather and agenda blocks** for the home screen. Music needs
  notification access and the agenda needs the calendar; each is asked for only
  when its block is used, and what they read stays on the phone. A calendar or
  player that is locked, hidden or in the private folder shows nothing there.
- **Four ready-made home screens** (Calm, Work, Family, Everything), in the
  introduction and in the settings. In the settings, the layout you had is saved
  under a name first, and "Saved layouts" takes you back to it.
- **Several widgets in one place.** Drop a widget on the middle of another, or
  use "Widget stack" in edit mode: up to five widgets or built-in blocks share the
  place, and a swipe up or down turns to the next one. It can also show the next
  one when you come back to the home screen; that is off until you turn it on.
- **Widgets and built-in blocks in the dock**, up to two rows tall. And up to
  three dock pages: with more than one, a swipe sideways on the dock turns them.
- **Its own widget list** with previews and sizes; widgets resize in both
  directions.
- **Pin requests**: other apps can add shortcuts and widgets to the home screen.
- Screen readers can move items, also to the next or previous page, and resize and remove them, without dragging.
- **A launcher lock that locks.** Off by default: a PIN, a password or a
  fingerprint is asked for after the screen was off. The phone's own lock opens
  it if you forget the code. Until now the setting was there but did nothing.
- **A PIN for the Personal Zone** can be set, and the zone closes again when the
  screen goes off.
- **Several home layouts**, saved by name. Switch between them from the home menu;
  they are part of backups.
- **A home screen that follows the day.** Off by default: morning, work, evening,
  Shabbat and hours of your own, each with its own suggestions and, if you like, a
  layout of its own. It only changes when you come back to the home screen.
- **Undo** in the home screen's edit mode, up to 30 steps back.
- **Hide the names** under icons, separately for the home screen, the dock and
  folders.
- **Drag between pages**: hold an item at the side of the screen and the page turns.
- **Backups to and from any file you choose**, also on Android 8 and 9.
- **Automatic backup**: daily, weekly or monthly, to Downloads or a NAS.
- **Import a home screen from a Nova Launcher backup** (Nova 7 and later): preview
  it, then add it as a new layout. The present home screen stays as it was. Names
  you gave apps in Nova come along, unless you already named the app here.
  Nova 9's smaller home screen layout file works too, without widgets and shortcuts.
- The page bar scrolls when there are more pages than fit.
- **Notes and tasks are in the backup.** If the Personal Zone has a PIN, only a
  backup with a password holds them, and the app says so.

### Changed
- A swipe with two fingers no longer counts as a swipe with one.
- Home no longer opens the system's usage access page, nor asks to send
  notifications, at every start. Usage access is asked for in the introduction and
  on the Statistics page, notifications when automatic backup is turned on.
- Returning to Home is lighter: the apps are ranked in the background.
- A wallpaper picture is there when the launcher opens, instead of a moment later,
  and news sources load at the same time.
- A new icon: a house that is also the Hebrew letter bet, with a themed version, a
  matching splash screen, and a small icon for notifications and the Quick Settings tile.
- The weekend follows the phone's region instead of being Friday and Saturday for
  everyone, and can be chosen in Settings → Appearance.
- News stays on screen when a source doesn't answer, marked as not up to date.
  CNN was removed: its feed is dead.
- Installs from Google Play include all seven languages, so changing the app's
  language works without a download.
- The dock holds up to two rows and takes folders. The row of three buttons under
  the clock is gone; long-press empty space, or use the search bar's menu.
- The old widget list and dock are converted on the first start. The layout is
  part of settings export and backup.
- Changing or removing a lock asks for it first, also from the long-press menu.
- A backup with a password asks for your lock codes first, because it holds them.
- A backup without a password no longer holds lock codes. Restoring never opens or
  removes a lock that is set on the phone.

### Fixed
- A backup with a password is no longer made when the saved locks can't be read; the app says so instead of leaving them out silently.
- Restoring a backup made without a password keeps the home places, names and gestures of apps that have since left the Personal Zone, and apps you hid stay hidden. The message says when the Zone's apps aren't in the backup.
- Icon shapes (Settings → Appearance) now change the icons: an adaptive icon is cut to the chosen shape instead of keeping the system's. With the default, rounded squares, icons may look different after the update.
- News dates are written in your language and time zone.
- Backups without a password no longer mention the apps in a Personal Zone that has a
  PIN. Restoring on the same phone keeps them.
- A lock pattern could be impossible to finish with the phone held sideways. More
  dialogs scroll on low screens.
- Home, Search, News, the Personal Zone and the lock screen could sit under the camera
  or the navigation buttons in landscape.
- An app menu could close by itself after the launcher was restarted in the background.
- The last row in Apps and in Search is no longer hidden under the navigation bar
  or the keyboard.
- The weather is renewed while you use the phone, about every half hour, if the clock
  is on the home screen; it stayed at that of the launcher's start.
- An app that was updated while the launcher was closed shows its new icon.
- The long-press menu of an app scrolls, so its last actions can be reached on a
  small screen.
- Habayta no longer offers an empty widget of its own that only showed an
  error.
- A crash when nothing on the phone could open a link, a number or a settings
  screen. It says so now.
- A damaged settings file no longer crashes the launcher at every start.
- An item that this version doesn't know, from a newer one, no longer makes the
  whole home screen or a backup unreadable. Only that item is left out.
- The minus of a temperature below zero stays on its left in Hebrew and Arabic.
- "Reduce motion" holds in the settings too.
- A work or private app that can't open no longer opens the personal copy instead,
  and hiding a work copy no longer hides the personal app.
- "Uninstall" in an app's menu and "Set as default" in the introduction work:
  Android dropped both requests without a word.
- Adding to a home page that was deleted, dropping on a dock with one row in
  landscape, and a new widget losing its page when the launcher was closed during
  its setup. A dropped item no longer jumps back for a moment.
- The button that removes an item is easier to hit, and the home menu opens with a
  screen reader.
- Badges count what is new since the app was last opened, once per notification.
  Suggestions count only when they stay on screen, and the analog clock rests in
  the background.
- Removing a shortcut of a work profile that is gone no longer breaks the
  shortcuts of the personal app.
- Lock codes work after restoring an encrypted backup on another phone. Codes
  from 10.x can't: after such a restore the app asks to set them again.
- Restoring a backup from an older version keeps the pages you arranged.
- A fault in the phone's key storage no longer opens every lock and forgets the
  codes. The phone's own lock opens them until the codes can be read again, or a
  new one is set.
- A file that isn't a backup is refused instead of resetting every setting.
- NAS backups: the address and the folder are joined correctly, a redirect no
  longer counts as success, and a missing folder is named.
- Typing a NAS address quickly no longer loses letters.
- Editing a full grid keeps every row on screen.
- A grid of ten or eleven rows on a phone held upright shrinks its cells to fit
  instead of starting to scroll.
- App names wrapped in invisible direction marks (some "Google" labels) sort
  with their letters instead of after all the Hebrew names.
- Searching in the app and widget pickers shows the results from the top.
- The clock changes with the minute.
- Icons on a tall grid are no longer tiny, and dock rows match the grid rows.
- The app picker lists the closest match first.
- A crash (or a wrong page name) after updating, once page settings had been
  saved by an earlier version.

---

## v10.2.0 — Quick tasks and notes
*Not released yet · versionCode 15, for Play internal testing.*

### Added
- **Quick tasks and notes** card in the Personal Zone. They are stored on the
  device only and are not part of any app backup.

### Changed
- Updated libraries and build tools, including androidx.biometric 1.4.0 (used
  by the fingerprint and face app lock). The database moves to schema 4.

### Fixed
- **Clock on light themes.** With Snow, or in light mode, the clock, date and
  weather line stayed white and could hardly be read. Until you pick a clock
  colour they now follow the theme. A colour you picked is kept. If you picked
  white before this version, pick it again: a stored white now means "follow
  the theme".
- **Instant answers in Hebrew** read left to right again: "5 km = 5000 m", not
  "km = 5000 m 5". The copied value is unchanged.

---

## v10.1.0 — Settings that do what their screens say
*Released 2026-10-29 · versionCode 14. Clock styles, bundled fonts, pin to dock, and location and language fixes.*

### Added
- **Clock style picker.** Settings → Appearance → Clock now offers Digital,
  Analog and Minimal. Analog gets its own size and colour controls for the
  hands and the second hand; Minimal shows the time alone, smaller and in a
  light weight. The clock's opacity now applies to the analog face too.
- **Pin to dock.** Long-press a personal app → Pin to dock / Unpin from dock,
  up to five apps. Before this nothing could ever add an app to the dock.
- **Long-press vibration switch** in Settings → Gestures.

### Fixed
- **Fonts.** Eleven of the sixteen fonts (Heebo, Rubik, Assistant, Varela
  Round, Open Sans, Montserrat, Poppins, Cairo, Frank Ruhl Libre, Secular One,
  Noto Sans) silently fell back to the system font. They now ship with the app
  (SIL Open Font License), which adds about 1.15 MB to the APK.
- The **Folders** and **General UI** font settings were saved but never used.
  They now set the smart-folder cards and the font of the whole interface.
- **Language picker on Android 8–12.** The choice was not saved and the layout
  direction stayed on the system language. It is now kept, and RTL/LTR follows it.
- **Location.** Weather and Shabbat times were stuck on Tel Aviv unless the user
  found the permission in system settings. Approximate location is now asked for
  in context (onboarding, switching on Shabbat times, "Use my location").
  Nothing changes about what is collected: still the last-known coarse location.
- With the 12-hour clock and seconds on, the seconds came after AM/PM
  ("02:30 PM:15").

### Removed
- Settings fields that had no screen and no effect: voice control, pinch to
  overview, shake to search, smart screen off, long-press action, home-button
  double tap, clock search/reminders, search-bar and lock-screen settings,
  lock-screen wallpaper, category tabs and custom categories, sort by
  category, UI scale, per-page top bar/dock/columns, private-folder lock flag,
  onboarding step and personal-zone lock method. Existing settings and backups
  that still contain them load as before.

---

## v10.0.0 — Profiles, wallpapers, gestures, Jewish calendar
*Released 2026-10-17 · versionCode 13. Work profile and Private Space, app shortcuts, wallpapers, gestures, smart search and the Jewish calendar.*

### Added
- **Work profile and Private Space.** Apps now come from every profile on the
  device. Work apps carry their badge, the Apps page filters All / Personal /
  Work, and work apps can be paused and turned back on. Android 15's Private
  Space gets its own section with Lock / Unlock; its apps never appear in
  suggestions or smart folders and are searchable only while the space is
  unlocked. Cloned apps are labelled as such.
- **App shortcuts.** Long-press an app to see its shortcuts (static, dynamic
  and pinned) and open them in the right profile.
- **Wallpapers.** Your own photos (through Android's photo picker) or
  built-in gradients, shown as one wallpaper everywhere, per page, by hour,
  by weekday — or your system wallpaper, static or live, behind the launcher.
  Brightness, contrast, saturation, warmth, blur, vignette and opacity per
  wallpaper, and an optional dim while scrolling.
- **Gestures.** Swipe up for apps, swipe down for the notification shade,
  double-tap the home screen to turn the screen off (Settings → Gestures).
  Double-tap uses an optional accessibility service that performs only two
  actions — screen off and open notifications — and cannot read the screen;
  the app explains this before sending you to Accessibility settings.
- **Smart search.** Hebrew ↔ English matching ("וואטסאפ" finds WhatsApp,
  "walla" finds וואלה), typo tolerance, initials ("gm" → Google Maps), and
  niqqud / final letters ignored — on the Apps page and in global search.
  Instant answers: a calculator ("15% of 80", "2^10") and unit conversion
  for length, weight, volume, speed and temperature, in English and Hebrew
  ("5 ק"ג לפאונד"), with a copy button.
- **Jewish calendar and Shabbat mode.** Hebrew date, holidays on the Israeli
  or diaspora schedule (Israel's national days with their official
  date-shift rules), and candle-lighting and Havdalah times calculated on the
  phone from your approximate location, or Tel Aviv. Shabbat mode: from
  candle lighting until nightfall, the home screen hides social,
  entertainment, game and shopping suggestions and notification badges and
  greets you with Shabbat Shalom. Nothing is blocked.
- **Suggestions that learn.** "Recommended now" remembers which suggestions
  were shown and which you actually tapped (fading over time) and ranks
  accordingly; connected headphones nudge media apps up. Reset it from the
  Statistics page.
- **Widgets, end to end.** Adding a widget runs its configuration screen,
  cancelled or removed widgets release their IDs, providers are told their
  real size, and widget height is resizable.
- **Optional update check** in Settings → About: off by default; when on, it
  asks GitHub's releases API at most once a day (or when you tap "Check now")
  and links to the release. Nothing is downloaded or installed by the app.
  Installs from an app store don't show it at all — updates come from the
  store.
- **Rate opens the right store.** Settings → About → Rate goes to the store
  the app was installed from (Galaxy Store, AppGallery, Aptoide, …).
- **Get it on Obtainium.** The README and website link to Obtainium, which
  installs and updates NoveLauncher straight from GitHub Releases.

### Not in this release
- **Google Drive backup is switched off.** The old option could never connect
  (see Fixed), and the new connection needs a Google Cloud setup that isn't in
  place yet, so Settings → Backup offers local and NAS backups only. The
  groundwork is in the code — Google Identity Services authorization, named
  backups in a NoveLauncher folder, and restore from Drive — behind a build
  switch, ready for a later release.

### Fixed
- **A Google Drive backup option that could never work.** Drive was offered as
  a destination, but the sign-in code had no caller, so it always failed — and
  Google has since removed the GoogleSignIn API it used. The broken option is
  gone (see Not in this release).
- **The language picker did nothing on Android 13+.** Choosing a language in
  Settings → Appearance now applies it immediately.
- **Home didn't take you home.** Pressing Home while the launcher was open left
  you in the app drawer or search; it now returns to the default page.
- **The Statistics page was always empty.** It read a table that nothing ever
  wrote. It now reads Android's usage statistics directly, by day, week or
  month.
- **Icon packs couldn't be applied.** They were listed in Settings but could
  not be selected. Now the chosen pack is applied everywhere; apps it doesn't
  cover keep their own icon, and work / cloned apps keep the system badge.
- **About linked to a dead domain.** The privacy policy and terms buttons
  pointed at `novelauncher.app`, which doesn't exist. About now links to the
  live website, privacy policy, terms and source code.
- **Onboarding flashed on every cold start**, in the default theme, before
  settings had loaded. The splash screen now stays up until they have.
- **Unreadable status bar.** A dark launcher theme on a phone in light mode got
  dark status- and navigation-bar icons. Their colour now follows the
  launcher's theme.
- **Back didn't close search.** System Back now closes the search overlay.
- Swipe up to open Apps silently did nothing on Android 12+ — the grid's
  stretch overscroll swallowed the gesture.
- Hidden and private-folder apps showed up in search results.
- An app with two launcher activities, or installed in two profiles, could
  crash the app grid.
- Wallpaper settings had no visible effect, and the gesture switches (in
  Settings since v5) did nothing. "Live wallpaper" mode now really shows the
  system wallpaper, and an hourly wallpaper without a start time counts as
  midnight instead of never showing.
- Candle-lighting and Shabbat-end times follow the launcher clock's 12/24-hour
  setting.
- Turning on double-tap-to-lock now explains the accessibility helper before
  enabling it.
- New donation links in Settings → About, the README and the website.

### Changed (technical)
- **targetSdk 36** — required by Google Play for new apps and updates since
  2026-08-31 — and compileSdk 37.
- Toolchain: AGP 8.7.3 → 9.4.1 with built-in Kotlin, Gradle 9.8.1,
  Kotlin 2.4.21, KSP 2.3.12. Gradle now runs on **JDK 21** (Paparazzi 2.0
  requires it, CI included); the app still compiles to Java 17 bytecode.
- Dependencies: Hilt 2.60.1, Room 2.8.5, play-services-auth 22,
  Robolectric 4.17, MockK 1.14, OkHttp 5, Compose BOM 2026.09,
  Lifecycle 2.11, Navigation 2.10 and current GitHub Actions.
- Sentry: `sentry-android-core` instead of the umbrella artifact. The release
  APK shrinks from 7.96 MB to 3.58 MB, with no NDK libraries left (so no
  16 KB page-size risk). Crash reporting stays off — no DSN is configured.
- Google Drive authorization moved to Google Identity Services'
  `AuthorizationClient` (`DriveAuth`), with Drive REST in `DriveClient`. It's
  off in this release (`BuildConfig.DRIVE_BACKUP_ENABLED = false`); turning it
  on needs an Android OAuth client per signing key in Google Cloud — see
  [GOOGLE_DRIVE_SETUP.md](assets/distribution/GOOGLE_DRIVE_SETUP.md).
- App list, launching and shortcuts through `LauncherApps` instead of
  `PackageManager`; entries are keyed by activity + profile.
- `LauncherActivity` split into `LauncherRoot`, `UnlockDialog`, `AppLaunch`,
  `WidgetHostController` and the gesture and wallpaper layers.
- Room schema v3 (`suggestion_feedback`) with a non-destructive migration.
  Migrations are written once as SQL and run through both Room APIs; the
  migration test uses the driver-based helper (the legacy one breaks on
  Windows paths) and covers 1→2, 2→3 and 1→3.
- New permissions: `ACCESS_HIDDEN_PROFILES` (Private Space), `EXPAND_STATUS_BAR`
  (normal; swipe-down fallback) and the optional `LockScreenAccessibilityService`
  — see [PLAY_POLICY_NOTES.md](assets/distribution/PLAY_POLICY_NOTES.md) for the
  Play Console declarations.
- Tests: new JVM suites for search matching, instant answers, feedback
  scoring, wallpaper rules, the update checker and install source, sunset
  maths and the Jewish calendar. A Hilt instrumented test drives the real
  `LauncherActivity` (home, app-lock flow) and passes on an Android 16
  emulator and in CI. Jacoco now reads AGP 9's class output (it had been
  reporting 0% against a stale directory); Paparazzi 2.0 goldens re-recorded.
- Baseline Profile: a new `:baselineprofile` module generated a ~24k-rule
  profile (cold start, app drawer, search), shipped with the app; plus a
  startup macrobenchmark.
- Code style: every Kotlin file formatted with ktlint 1.8, and ktlint is now a
  blocking CI check.

---

## v9.3.0 — Infrastructure, testing and performance overhaul
*Released 2026-08-14 · versionCode 12*

### Fixed
- **Debug builds could not be installed over each other.** Every CI run
  generated its own random debug signing key, so a newer debug APK failed
  with "App not installed as package conflicts with an existing package".
  Debug builds now sign with a committed, throwaway keystore, so local and CI
  builds always share one signature.
- **The app crashed on every launch** once crash reporting was added — the
  Sentry SDK auto-initialises from a ContentProvider before the app's own
  code runs, and threw because no DSN is configured. Auto-init is now
  disabled; initialisation is fully controlled by the app.

### Added
- Disk-backed icon cache that warms the in-memory cache on cold start.
- Optional crash reporting (Sentry), opt-in via a `SENTRY_DSN` build-time
  variable — inert and sends nothing when unset.
- Root/tamper detection surfaced as an informational banner in Security
  settings (deterrent only — it never gates or weakens any feature).
- Runtime `POST_NOTIFICATIONS` request, so scheduled-backup failure alerts
  can actually appear.
- Last backup status (time + success/failure) in Settings → Backup.
- Room schema v2 with indices on the statistics tables, via a real
  non-destructive migration.
- Screenshot tests (Paparazzi), a MockWebServer contract test for the weather
  API, a Room migration test, an icon-cache disk round-trip test and use-case
  tests for notification-badge suppression.
- Release-on-tag workflow that builds and drafts a GitHub Release with the
  APK and AAB attached.

### Changed
- CI split into parallel build / test / instrumented-test jobs.
- R8 full mode and Gradle configuration cache enabled.
- Dependabot now requires manual review for major bumps of the security
  libraries.

---

## v9.2.0 — Language picker, custom RSS, quick-settings tile
*Released 2026-08-08 · versionCode 11*

### Added
- **In-app language picker** — the app already supported multiple languages
  internally, but nothing let you choose one. Now 7 are selectable:
  Hebrew, English, Arabic, French, Russian, and new Spanish and German.
- **Custom RSS news sources** — add your own feeds alongside the built-ins.
- **Quick Settings tile** to lock the launcher instantly.
- **Notification badge snooze** — mute badges for an hour or until tomorrow.
- Notification badges are now actually rendered on home-screen icons.
- Settings are now searchable from Global Search.
- Automatic pruning of old local backups, keeping the newest N.
- NAS/WebDAV backups create the target directory automatically.
- A notification when a scheduled backup fails, instead of failing silently.
- News falls back to the last cached results when the network is unavailable.

---

## v9.1.0 — Accessibility, encrypted backups, dynamic colour
*Released 2026-08-07 · versionCode 10*

### Added
- Password-protected portable backups (PBKDF2-derived AES-256-GCM), so an
  exported file can be restored on a different device.
- Material You dynamic colour on Android 12+.
- Static app shortcuts (long-press the launcher icon).
- Reduce-motion support across animated screens.
- An explainer in Security settings about what app lock does and does not
  protect against.

### Changed
- CI hardening: lint, ktlint and coverage reports uploaded on every run.

---

## v9.0.0 — Full internationalisation, hardened crypto, wired-up features
*Released 2026-06-26 · versionCode 9*

### Added
- Complete internationalisation — every UI string moved to resources across
  Hebrew, English, Arabic, French and Russian.
- PBKDF2-HMAC-SHA256 credential hashing with a per-install salt, and
  AES-256-GCM encryption of security settings at rest via the Android Keystore.
- Failed-attempt lockout with exponential backoff, persisted so a force-stop
  cannot reset it.
- A process-wide crash handler and an in-memory icon cache.
- A support button for the project.

### Fixed
- Several features that existed in code but were never reachable are now
  wired up: weather under the clock, icon packs, usage statistics, global
  search, the analog clock face and the home dock.

---

## v8.0.0 — Logo redesign, splash screen, privacy policy
*Released 2026-06-03 · versionCode 8*

### Added
- A new logo system: full-colour icon, monochrome variant and a horizontal
  lockup.
- A splash screen on cold start.
- Themed icon support on Android 13+.
- Privacy policy and terms of service.

### Fixed
- An app-lock bypass — every launch path now routes through the lock check.
- Local backups now use `MediaStore.Downloads` on Android 10+, where the
  legacy path silently failed.
