# Roadmap

> עברית: מפת הדרכים של Habayta בקצרה (באנגלית). אין התחייבות לתאריכים.

A status list for **Habayta** (NoveLauncher until version 20.0), a private Android launcher with Hebrew (RTL) support. It shows what has shipped, what is next and what is only an idea. There are no dates, and items can change or be dropped. Release details are in the [CHANGELOG](CHANGELOG.md).

## In 20.0

- **Home screen** — a free grid with apps, folders, shortcuts and widgets, a dock of up to two rows, several saved layouts, undo, ready-made screens, and a home screen by time of day.
- **Live blocks** — clock, battery, music, weather and agenda.
- **Moving in** — import of a home screen from a Nova Launcher backup.
- **Gestures** — choose what each one does, also on a single icon.
- **Apps and search** — sorting, a strip of letters and own folders in the drawer; app shortcuts and quick actions in search; own name and picture for any app.
- **Locks and backups** — a lock for the launcher, a PIN for the Personal Zone, backup to any file, daily, weekly or monthly.
<!-- 20.0-COND:stacks -->
- **Widget stacks** — several widgets in one place.
<!-- /20.0-COND:stacks -->
<!-- 20.0-COND:dock-widgets -->
- **Widgets in the dock.**
<!-- /20.0-COND:dock-widgets -->
<!-- 20.0-COND:landscape -->
- **Landscape and large screens** — a layout of their own.
<!-- /20.0-COND:landscape -->

## Shipped earlier

- **Profiles** — work profile and Private Space, long-press shortcuts.
- **Search and suggestions** — Hebrew/English search with typo correction, a calculator and unit conversion, suggestions that learn from what you open, usage statistics.
- **Look** — themes, fonts, icon packs, wallpapers by page, time or day.
- **Calendar** — Jewish calendar, holidays, candle-lighting and Havdalah times, Shabbat mode.
- **Security** — app lock (PIN, password, pattern or biometric), encrypted settings, password-protected backups to the phone or a NAS.
- **Languages** — seven languages with an in-app picker.
- **Engineering** — unit, screenshot and instrumented tests, a Baseline Profile and CI.

## Next

- Google Play, and then more app stores.

## Later

- Backup to cloud storage, once the sign-in is in place.
- Suggestions from a model that learns on the phone, in place of today's formula.
- Crash reports that the user can choose to send.
- Tablet screenshots and a promo video.
- Make the instrumented-test CI job blocking.
- Carry wallpaper images across devices in a settings export.

## Not planned

- Distribution through stores whose rules require an open-source license (F-Droid, IzzyOnDroid), for as long as the project is not open source.
- Amazon Appstore.

Ideas and bug reports are welcome as [issues](https://github.com/DrummingBird1/Habayta/issues).
