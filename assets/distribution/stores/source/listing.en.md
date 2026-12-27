<!--
Master English store copy for 20.0. build_kits.py splits this file on its
"## key" headings and writes each store's listing.en.md, checking the store's
length limits. Edit here, then re-run the script; don't edit the generated files.
Keep it in step with ../../STORE_LISTING.md. No other store may be named here.
Keys used: title, short, short_tiny, full, full_compact (optional), whats_new,
keywords, reviewer_note (English only).
-->

## title
Habayta: Private Launcher

## short
A private home screen that learns which apps you use and keeps it on your phone

## short_tiny
A private home screen that learns

## full
Habayta (formerly NoveLauncher) is an Android home screen that learns from the way you use your phone, and keeps what it learns on your phone. No account, no ads, no analytics.

YOUR HOME SCREEN
Put apps, folders, widgets and shortcuts anywhere on the grid, on as many pages as you need. Drag, resize, remove and undo. Start from a ready-made screen filled with your own apps, or save several layouts of your own. It also imports a home screen from a Nova Launcher backup.

A SCREEN THAT FOLLOWS YOUR DAY
Set suggestions, and a layout if you like, for the morning, for work, for the evening or for Shabbat.

SUGGESTIONS THAT LEARN
Apps are ordered by the time of day, by how often and how recently you use them, and by the suggestions you open.

LIVE BLOCKS
The clock, the weather for the next hours and days, the battery, the music that is playing, and today's and tomorrow's events from your calendar.

SEARCH
Every installed app, its shortcuts, settings and quick actions in one box. Hebrew and English spellings, typos and initials all work, and so do calculations and unit conversions.

APP DRAWER
By category, name, use or install date, with a strip of letters and folders you make yourself.

YOUR STYLE
12 colour themes, Material You, 16 fonts, 12 icon shapes, icon packs, your own name and picture for any app, and wallpapers that change by page, hour or weekday.

GESTURES
Choose what a swipe with one or two fingers, a double tap, a pinch or a turn does on the home screen.

ACCESSIBILITY SERVICE: OPTIONAL, OFF BY DEFAULT
Habayta uses Android's AccessibilityService API for one feature, "Habayta gestures". The service performs only three actions: turning the screen off, opening the notification shade and opening quick settings, and only when you make a gesture you set to do that. It cannot read what is on your screen or what you type, and it does not collect, store or share any data. It is not an accessibility tool for people with disabilities. You turn it on yourself in Android's settings, after an explanation in the app, and you can turn it off at any time. The rest of the launcher works without it.

LOCKS
Lock single apps or the launcher itself with a PIN, a password or a fingerprint, apps also with a pattern, and the Personal Zone with a PIN. A lock keeps curious hands away; a locked app can still be opened from recent apps or notifications.

JEWISH CALENDAR AND SHABBAT MODE
Hebrew date, holidays, and candle-lighting and Havdalah times calculated on the phone. Shabbat mode hides distracting suggestions and badges until nightfall.

WORK PROFILE AND PRIVATE SPACE
Work apps keep their badge and can be paused. Android 15's Private Space has its own section.

BACKUPS
To a file you choose, to Downloads or to your own NAS, by hand or every day, week or month. A password encrypts the file.

RSS PAGE
Headlines from 11 Hebrew and English sources and from any feed you add. The page can be turned off.

WHAT HABAYTA CAN ACCESS, AND WHY
- Installed apps: a launcher has to show, search and open all of them.
- Usage access (optional): to order the apps and show your usage statistics.
- Notification access (optional): for unread counts and the music block. It does not read the text of notifications.
- Approximate location (optional): for the local weather and Shabbat times.
- Calendar (optional): for the agenda block.
We receive none of this. Only the approximate location is sent out, to the weather service.

WHEN IT GOES ONLINE
For the weather, the feeds and news sites that are turned on, and backups to your NAS.

Hebrew, English, Arabic, French, Russian, Spanish and German, with right-to-left support.

Built with the help of AI and reviewed by the developer.

## whats_new
NoveLauncher is now Habayta. Your settings stay.
- Arrange the home screen freely, save several layouts, undo
- A home screen that changes by time of day
- Weather, music, battery and agenda blocks
- Choose what every gesture does
- Your own name and icon for any app
- App drawer: sorting, letters, folders
- Launcher lock, and backups to any file or on a schedule
- Import a home screen from another launcher's backup

## keywords
launcher, home screen, privacy, no ads, widgets, gestures, icon packs, themes, wallpapers, app lock, app drawer, work profile, Hebrew, Jewish calendar, Shabbat, RTL

## reviewer_note
Habayta (formerly NoveLauncher, same package name) is a home-screen (launcher) app. To test it, install it, open it and finish the short introduction, then set it as the default Home app when asked (or in Settings > Apps > Default apps > Home app). No account or login is needed, and there are no ads or in-app purchases.

Why it asks for each sensitive permission:
- Usage access (PACKAGE_USAGE_STATS, optional): orders the suggested apps and feeds the Statistics page. Processed only on the device.
- QUERY_ALL_PACKAGES: a launcher has to list every installed app in its app drawer and search.
- Notification access (optional): counts unread notifications for the badges on app icons, and lets the Music block show what is playing. The text of notifications is not read.
- Approximate location (optional): local weather from Open-Meteo, and candle-lighting times calculated on the device.
- Calendar (optional): asked for only when the user adds the Agenda block. Read on the device only.
- Contacts: the app does not ask for this. If the user allows it in Android's settings, contacts appear in search. Nothing leaves the device.
- Accessibility service (optional, off until the user turns it on): performs exactly three global actions, only when the user makes a gesture set to do that: turning the screen off, opening the notification shade and opening quick settings. It never retrieves window content (canRetrieveWindowContent="false"), and the app shows a full explanation before sending the user to Accessibility settings. To see it: Settings > Gestures, choose "screen off" for a gesture.
- ACCESS_HIDDEN_PROFILES: shows Android 15 Private Space apps in their own section when Habayta is the default home app.
- EXPAND_STATUS_BAR: opens notifications or quick settings by gesture when the accessibility service is off.
- Biometric: optional fingerprint unlock for apps and the launcher.
- Post notifications: only to report an automatic backup that failed.
