# Play Console: permission and API notes

Why Habayta uses each sensitive permission and API, and text for a reviewer,
written against version 20.0. The answers to enter in the Console's forms are in
[PLAY_CONSOLE_ANSWERS.md](PLAY_CONSOLE_ANSWERS.md).

Two uses have forms of their own, the **AccessibilityService API** and
**`QUERY_ALL_PACKAGES`**. The others had none at the time of writing (December
2026), but reviewers ask about them.

If the app starts using one of these differently, update the declaration before
the release that changes it: Play treats an outdated declaration as an
undeclared use.

| What | Where in the code | Play Console |
|---|---|---|
| AccessibilityService | `ui/gestures/LockScreenAccessibilityService.kt`, `res/xml/lock_screen_accessibility.xml` | App content → **Accessibility API** declaration and video. Also described in the store listing |
| `QUERY_ALL_PACKAGES` | `AndroidManifest.xml` | App content → **Permissions declaration** |
| `PACKAGE_USAGE_STATS` | `data/UsageStatsRepository.kt` | No form, review notes |
| Notification listener, with media sessions | `data/LauncherNotificationListener.kt`, `data/media/NowPlayingReader.kt` | No form, review notes |
| `READ_CALENDAR` | `data/calendar/CalendarRepository.kt` | No form, review notes |
| `ACCESS_COARSE_LOCATION` | weather and Shabbat times | Data safety |
| `READ_CONTACTS` | search | No form. The app never asks for it |
| `ACCESS_HIDDEN_PROFILES` | `data/InstalledAppsRepository.kt` | No form, review notes |
| `EXPAND_STATUS_BAR`, `SET_ALARM` | gestures, quick actions in search | Normal permissions, nothing to declare |

---

## 1. AccessibilityService API

The service is **not** an accessibility tool: it is declared with
`android:isAccessibilityTool="false"`. For such a use Play requires a prominent
explanation in the app, clear consent, a declaration with a video, and a mention
in the store listing. The listing is what was missing when the submission of
2026-11-23 was rejected.

It performs **exactly three** global actions, and only when the user makes a
gesture that the user set to do that:

| Action | Constant | Without the service |
|---|---|---|
| Turn the screen off (Android 9+) | `GLOBAL_ACTION_LOCK_SCREEN` | Not available |
| Open the notification shade | `GLOBAL_ACTION_NOTIFICATIONS` | Android's status bar service, which some manufacturers block |
| Open quick settings | `GLOBAL_ACTION_QUICK_SETTINGS` | The same |

It is declared with `canRetrieveWindowContent="false"`, ignores the events it
receives, and never reads, stores or sends data. It is off by default.

**The explanation in the app** is the `gesture_lock_setup_body` string, in all
seven languages. It has to say this:

> To turn the screen off, Habayta uses an optional Android accessibility service.
> It performs only three actions: turning the screen off, opening the notification
> shade and opening quick settings, and only when you make a gesture you set to do
> that. It cannot read what's on your screen or see what you type, and it does not
> collect any data. You can turn it off any time in Accessibility settings.

> כדי לכבות את המסך, Habayta משתמש בשירות נגישות אופציונלי של Android. השירות
> מבצע שלוש פעולות בלבד: כיבוי המסך, פתיחת מגירת ההתראות ופתיחת ההגדרות המהירות,
> ורק בעקבות מחווה שהוגדרה לכך. השירות לא יכול לקרוא את מה שמוצג על המסך או לראות
> מה מוקלד, ולא אוסף מידע כלשהו. אפשר לכבות אותו בכל עת בהגדרות הנגישות.

It opens as a dialog of its own with two buttons, **Open accessibility settings**
and **Cancel**, at two moments, both only while the service is off:

- when the user chooses "screen off" for a gesture in Settings → Gestures;
- when the user makes such a gesture on the home screen.

| Play's requirement | Habayta |
|---|---|
| Inside the app, not only in the listing or the policy | A dialog in the app |
| Shown in normal use | When the action is chosen, and again on the gesture itself |
| Says what is accessed and how it is used | Three actions, no screen content, no typing, no data collected |
| Not mixed with other explanations | A dialog for this service only |
| Clear consent | The user taps **Open accessibility settings**, then turns the service on in Android's own settings |
| Not replaced by the service description | The description in Android's settings repeats it, but the dialog is the disclosure |

On Android 13 and newer a build installed from outside a store shows the service
as a *restricted setting* until it is allowed from App info. Record the video with
a build installed from the internal testing track.

---

## 2. `QUERY_ALL_PACKAGES`

The text to paste is in
[PLAY_CONSOLE_ANSWERS.md](PLAY_CONSOLE_ANSWERS.md#4-query_all_packages-declaration).

If a reviewer asks whether a narrower method would do: the app drawer itself comes
from `LauncherApps`; the Statistics page, the pickers for locked and hidden apps,
and finding icon packs are what need full visibility.

Do not write that the list "never leaves the device": the lists of hidden and
locked apps are part of a backup, which the user may send to their own NAS, and of
Android's own backup.

---

## 3. `PACKAGE_USAGE_STATS` (usage access)

> Habayta uses Usage access for two features the user sees: ordering suggested
> apps by how the user uses them, and the Statistics page (screen time by day, week
> or month). It reads which apps were opened, when and for how long. This is
> processed on the phone and never transmitted. The introduction explains the
> reason before it opens Android's settings, and the step can be skipped; the
> launcher then works without usage-based order and statistics.

---

## 4. Notification access

> Habayta uses notification access for two things. Unread badges: it reads the
> package name of the app that posted a notification and counts them. It does not
> read titles or text, and ongoing notifications are skipped. The counts stay in
> the app's database on the phone. The Music block, if the user adds it: Android
> gives media sessions only to apps with this access; the block shows the title,
> artist and cover of what is playing and its play, next and previous buttons. This
> is read only while the block is on screen and is not stored. Apps the user hid or
> locked are not shown. Nothing is transmitted.

---

## 5. `READ_CALENDAR`

New in 20.0.

> Habayta asks for calendar access only when the user adds the Agenda block to the
> home screen, or taps that block. It shows today's and tomorrow's events, and only
> reads. Events are not stored, logged or transmitted. After a refusal the block
> says so and everything else works.

---

## 6. `ACCESS_COARSE_LOCATION`

> Approximate location is optional. The app asks for it only in context: in the
> optional step of the introduction, when Shabbat times are switched on, or from a
> "Use my location" button. It is sent to one place, the Open-Meteo weather service,
> to get the forecast. Shabbat times are calculated on the phone. Without the
> permission both use a default city.

---

## 7. `READ_CONTACTS`

> The app never asks for this permission. If the user allows Contacts for Habayta
> in Android's settings, search also shows matching contacts. They are read on the
> phone only.

---

## 8. `ACCESS_HIDDEN_PROFILES` (Private Space, Android 15+)

Android gives this permission only to the default home app.

> Habayta declares ACCESS_HIDDEN_PROFILES so that, when the user has set it as the
> default home app on Android 15 or later, it can show the apps in the user's
> Private Space, as the system launcher does. They are kept in their own section
> with a lock button. While the space is locked the launcher shows none of its apps,
> and they are never used for suggestions, automatic folders or search. On older
> Android versions, or while Habayta is not the default home app, the permission has
> no effect.

---

## Related

- Data safety answers: [PLAY_CONSOLE_ANSWERS.md](PLAY_CONSOLE_ANSWERS.md#5-data-safety)
- Privacy policy: <https://drummingbird1.github.io/Habayta/privacy.html>
- Google Drive OAuth setup, for later: [GOOGLE_DRIVE_SETUP.md](GOOGLE_DRIVE_SETUP.md)
