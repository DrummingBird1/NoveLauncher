# Permission justifications (all stores)

What Habayta asks for and why, worded for store reviewers. Every store
here either has a free-text "notes for the reviewer" field or asks about
sensitive permissions in its review emails, and these answers fit both. A
paste-ready version is the "Comments to the certification team" / "Remarks"
block in each kit's `listing.en.md`. Keep this file in step with the Google
Play answers in [../PLAY_POLICY_NOTES.md](../PLAY_POLICY_NOTES.md), which has
longer text for each of these, and with
[AndroidManifest.xml](../../../android/app/src/main/AndroidManifest.xml).

**Every store needs one fact up front:** Habayta is a home-screen app.
Most of these permissions only make sense for a launcher, and the app does
nothing useful until it's set as the default Home app.

## Sensitive permissions

| Permission | Required? | Why | Where the data goes |
| --- | --- | --- | --- |
| `PACKAGE_USAGE_STATS` (Usage access) | Explained during onboarding, then granted in Android's Usage access settings. Optional: the launcher works without it, just without usage-based ranking and statistics. | Ranks apps in "Recommended now" by time of day, frequency and recency, and feeds the Usage statistics page | Read and processed on the device only. Never sent. |
| `QUERY_ALL_PACKAGES` | Required | A launcher's core job is listing and searching every installed app. The app grid itself comes from `LauncherApps`; full visibility is needed by the Usage statistics page (apps without a launcher icon), the app pickers for lock/hidden apps, and icon-pack discovery. | Stays on the device |
| `BIND_NOTIFICATION_LISTENER_SERVICE` (Notification access) | Optional, user-enabled | Counts unread notifications per app to draw badges on icons. If the user adds the Music block, Android also needs this access to show what is playing and its play, next and previous buttons. | From notifications it reads only the posting app's package name; per-app counts (package, number, time of the latest) are kept in the launcher's local database, and titles and text are never read, stored or sent. What is playing is read only for the block and is not stored. |
| `ACCESS_COARSE_LOCATION` | Optional, asked for in context (introduction, Shabbat times, "Use my location") | Local weather, and candle-lighting / Havdalah times | Approximate coordinates go to Open-Meteo, for the weather request only. Shabbat times are calculated on the device. Without the permission, both use Tel Aviv. |
| `READ_CALENDAR` | Optional, asked for only when the user adds the Agenda block or taps it | Shows today's and tomorrow's events on the home screen | Read on the device only. Not stored, not sent. |
| `READ_CONTACTS` | Optional. The app doesn't ask for it; it works if the user allows it in Android's settings | Shows matching contacts in search results | Read on the device only |
| AccessibilityService (`LockScreenAccessibilityService`) | Optional, off until the user enables it | Performs exactly three global actions, and only when the user makes a gesture set to do that: turn the screen off, open the notification shade, open quick settings | Reads no window content (`canRetrieveWindowContent="false"`, `isAccessibilityTool="false"`). The explanation (`gesture_lock_setup_body`, all 7 locales) opens as a dialog when the user chooses "screen off" for a gesture, and again when the gesture is made while the service is off, before the user is sent to Accessibility settings. |
| `ACCESS_HIDDEN_PROFILES` | Install-time | Shows Android 15+ Private Space apps in their own lockable section (Android only grants it to the default home app) | Stays on the device |
| `EXPAND_STATUS_BAR` | Install-time (normal) | A gesture opens notifications or quick settings when the accessibility service is off | n/a |
| `SET_ALARM` | Install-time (normal) | Alarm and timer as quick actions in search; the phone's clock app sets them | n/a |
| `USE_BIOMETRIC` / `USE_FINGERPRINT` | Install-time (normal) | Optional fingerprint or face unlock for locked apps and the launcher | Handled by Android's BiometricPrompt. The app never sees biometric data. |
| `POST_NOTIFICATIONS` | Optional, asked for when automatic backup is turned on (Android 13+) | Only to report an automatic backup that failed | n/a |
| `READ_EXTERNAL_STORAGE` (Android 12 and older only) | Declared, not used | Nothing asks for it: files are opened through Android's file picker | n/a |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Install-time | Weather (Open-Meteo), the RSS feeds that are turned on, a news site if the user chooses to show one, backups to the user's own NAS, optional once-a-day update check (GitHub API) | Only to those services. There are no ads, analytics or tracking SDKs. |
| `BIND_APPWIDGET`, `VIBRATE` | Install-time | Hosting home-screen widgets; haptic feedback | n/a |

## Things reviewers sometimes ask

- **Crash reporting:** the Sentry library is compiled in, but no DSN is
  configured in any build, so it never starts and sends nothing.
- **App lock** is described in the listing as a deterrent, not a security
  guarantee. No third-party launcher can stop an app from being opened from
  notifications, the recent-apps screen or another launcher.
- **Update check** (Settings → About, off by default): at most once a day it
  asks GitHub's public API for the latest release number and, if newer, shows
  a link to the release page. The app never downloads or installs anything
  itself. When a store installed the app (Google Play, Galaxy Store,
  AppGallery, Aptoide, Uptodown, APKPure), the check is hidden entirely and
  never goes online, and Rate opens that store.
- **Google Drive backup is switched off** in every build, so no store build offers
  it, and nothing else needs Google Play services. Local and NAS backups work on
  every phone.
- **Import of a home screen:** the user can pick a backup file made by Nova
  Launcher. It is read on the device only, and nothing is sent.
