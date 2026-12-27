# Privacy Policy — Habayta

**Effective date:** April 25, 2026
**Last updated:** December 26, 2026

> The published version is <https://drummingbird1.github.io/Habayta/privacy.html>
> (source: [`docs/privacy.html`](../../docs/privacy.html)). Keep the two in the same words.

Habayta ("we", "our", or "the app") is an Android launcher. Until version 20.0 it was called NoveLauncher. This policy explains what data the app reads, what it does with it, and what you can decide.

**In short:** Habayta has no servers and no accounts, and we receive nothing about you. What it learns from your app use stays on your phone. If you allow location, your approximate location goes to the weather service. The app also goes online for the news sources that are turned on, a news site if you choose to show one, backups to your own NAS, and an update check you can turn on. Section 3 lists every connection.

## 1. Information the App Uses on Your Device

Habayta reads the following on your phone. None of it is sent to us; we have no server to send it to.

### 1.1 App Usage Statistics

- **What:** Which apps you open, when, and for how long
- **Permission:** `PACKAGE_USAGE_STATS` ("Usage access", which you grant in Android settings)
- **Why:** To put the apps you are likely to need first, to suggest apps that fit the time of day, and to show the Statistics page
- **Where it goes:** Read from Android's usage-statistics service and processed on the device. The app keeps its own learning data — how often each suggestion was shown and how often you tapped it — in a local database. You can reset it from the Statistics page.
- **Sharing:** Never transmitted anywhere

### 1.2 Installed Apps, Work Profile and Private Space

- **What:** Names, package IDs, icons and shortcuts of installed apps, including apps in a work profile, a cloned-apps profile, or Android 15's Private Space
- **Permissions:** `QUERY_ALL_PACKAGES`, `ACCESS_HIDDEN_PROFILES` (Private Space; only effective while Habayta is your default home app)
- **Why:** To display and launch them. Private Space apps appear only in their own section and only while the space is unlocked; they are never used for suggestions.
- **Sharing:** Never transmitted

### 1.3 Notifications and Music (Optional)

- **What:** Which app posted a notification, how many are active and when the latest one arrived. Not their title or text. If you add the Music block to the home screen, Android's notification access also lets the app read what is playing: the title, the artist, the cover picture and which app plays it
- **Permission:** Notification access (`BIND_NOTIFICATION_LISTENER_SERVICE`), which you turn on yourself in Android's settings
- **Why:** Unread badges on app icons, and the Music block with its buttons
- **Where it goes:** The counts are kept in the app's database on the phone. What is playing is read only for the block, and is not stored. A player that you hid or locked shows nothing there
- **Sharing:** Never transmitted

### 1.4 Location (Optional)

- **What:** The approximate location Android already has cached. The app never asks for a new location fix.
- **Permission:** `ACCESS_COARSE_LOCATION`
- **Why:** Local weather, and the holiday, candle-lighting and Havdalah times of the Jewish calendar
- **Sharing:** The weather request sends the approximate coordinates to Open-Meteo (see section 3). Jewish-calendar times are calculated on the phone and are never sent anywhere.
- **Opt out:** Don't allow location, or take the permission back in Android's settings. The app then asks for the weather in a default city (Tel Aviv), and uses that city for the calendar times.

### 1.5 Contacts (Optional)

- **What:** Contact names and phone numbers
- **Permission:** `READ_CONTACTS`. The app does not ask for it. Search shows contacts only if you allow Contacts for Habayta in Android's settings
- **Why:** To include contacts in search results
- **Sharing:** Never transmitted

### 1.6 Biometric Authentication (Optional)

- **What:** Fingerprint or face authentication results (only "success/failure", not biometric data itself)
- **Why:** To unlock locked apps and the launcher
- **Sharing:** Handled entirely by Android system, never accessed by us

### 1.7 Pictures (Optional)

- **What:** Only the pictures you pick, for a wallpaper or for an app's icon. Android's picker gives the app access to that one picture, not to the rest of your gallery
- **Where it goes:** A smaller copy is kept in the app's private storage. The copy of an icon picture is deleted when no app uses it any more
- **Sharing:** Never sent by the app. Pictures you chose as app icons are included in the backups you make; wallpaper pictures are not. Android's own backup may include both (see section 2)

### 1.8 Gestures Accessibility Service (Optional)

- **What it does:** The "Habayta gestures" service uses Android's AccessibilityService API to perform exactly three actions, and only when you make a gesture that you set to do them: turning the screen off, opening the notification shade, and opening quick settings
- **What it cannot do:** It is declared without permission to read window content, so it cannot read what is on your screen or what you type. It collects, stores and shares no data
- **Permission:** `BIND_ACCESSIBILITY_SERVICE`. It stays off until you turn it on in Android's Accessibility settings, after an explanation in the app, and you can turn it off at any time. Without it, notifications and quick settings open through Android's status bar (`EXPAND_STATUS_BAR`), and the screen cannot be turned off with a gesture
- **Sharing:** Nothing to share

### 1.9 Headphones

- **What:** Whether headphones are connected right now (no permission needed)
- **Why:** A small ranking hint — for example, media apps are more likely to be useful with headphones on
- **Sharing:** Checked at the moment of ranking; not stored, never transmitted

### 1.10 Calendar (Optional)

- **What:** The title, time, place and colour of events in the calendars shown on your phone
- **Permission:** `READ_CALENDAR`. The app asks for it only when you add the Agenda block to the home screen or tap it. It never writes to the calendar
- **Why:** To show today's and tomorrow's events on the home screen
- **Sharing:** Read on the phone only; not stored by the app and never transmitted

### 1.11 Notes and Tasks

- **What:** What you write on the notes and tasks card of the Personal Zone
- **Where it goes:** Kept in the app's database on the phone, and included in the backups you make (section 2)
- **Sharing:** Never sent anywhere else

### 1.12 Home Screen Import (Optional)

- **What:** A Nova Launcher backup file that you pick, to bring its home screen over
- **Where it goes:** Read on the phone only: where apps, folders, shortcuts and widgets were, and their names. You see a preview first; what you accept becomes one of your saved layouts
- **Sharing:** Never transmitted

## 2. Optional Backups

Backups are off unless you set them up. A backup is a file with your launcher settings: the home layouts, the lists of hidden and locked apps and of the apps in your Personal Zone, the news sources, names and pictures you gave to apps, your notes and tasks, and the address, folder and user name of your NAS. The NAS password and wallpaper pictures are never included.

If you set a backup password, the file is encrypted with AES-256-GCM, using a key made from that password. Only such a backup holds lock codes, and they are hashed, never plain text. A backup without a password can be read by anyone who has the file, so it leaves out every lock code, and if the Personal Zone has a PIN, also its notes and tasks and the names and pictures you chose for its apps. Automatic backups (daily, weekly or monthly) have no password.

- **On the phone:** To Downloads/Habayta, or to a file you choose. The app sends it nowhere. If you choose a place that belongs to a cloud app, that app uploads it under its own policy.
- **NAS / WebDAV:** To the address you enter, over HTTPS only. The NAS password is stored encrypted on the phone.
- **Google Drive, OneDrive and Box:** Habayta has no backup of its own to any of them. If one is added later, this policy will describe it before the version that offers it is released.
- **Android's own backup:** If backup to your Google account is on in Android's settings, Android may include the launcher's settings, home layouts and chosen pictures in your personal device backup. Usage data, notification counts, notes and tasks are left out of it. Lock codes and NAS details in it are encrypted with a key that never leaves your phone. This backup is between you and Google, and you can turn it off in Android's settings.

## 3. Network Connections

These are all the connections Habayta itself makes:

| Service | When | Data sent |
|---|---|---|
| Open-Meteo `api.open-meteo.com` | When the launcher starts and when you return to it, about every 30 minutes at most, while the clock or the weather block is on the home screen | Your approximate latitude/longitude if you granted location permission; otherwise the coordinates of the default city |
| RSS news feeds (the publishers that are turned on) | When the News page opens. ynet, Walla and Google News Israel are on by default; you can change them, add your own feeds, or turn the page off | No personal data — a standard request for the feed |
| A news site (opt-in) | Only if you set the News page to show a news site instead of headlines | The site opens inside the app as in a browser. It can use cookies and its own scripts, under its own policy |
| Your NAS (opt-in) the address you enter | When a backup to the NAS runs | Your backup file and the NAS username/password you entered, over HTTPS |
| GitHub releases API (opt-in) `api.github.com` | At most once a day while "Check for updates automatically" is on (off by default), or when you tap "Check now" in Settings → About | No personal data — the request names the app version in its User-Agent. The app only shows a link to the release; it never downloads or installs anything itself |

Like any internet request, each of these reveals your IP address to the server it reaches; those services' own privacy policies govern what they do with it. Links you open (news articles, the website or store page from Settings → About) open in your browser or the relevant app. A web search from the launcher opens Google in your browser with what you typed, only when you tap that result. Widgets on your home screen are drawn by the app that provides them, under that app's own policy.

Shipped builds contain no analytics, advertising or tracking SDKs. The source code includes an optional crash-reporting library, but no reporting endpoint is configured in any published build, so it is inactive and sends nothing.

**This website.** The project website (not the app) uses Cloudflare Web Analytics to count page visits. It sets no cookies. Cloudflare receives the standard details of each visit, such as the page address, the referrer and browser information, under its own privacy policy.

## 4. Data Retention

- All data is stored locally on your device
- The latest weather forecast is kept to show when there is no connection
- Reset what suggestions have learned from the Statistics page
- Clear all data via Android Settings → Apps → Habayta → Storage → Clear Storage
- Uninstalling removes everything on the device. Backup files you saved to your NAS stay there until you delete them

## 5. Children's Privacy

Habayta does not target children under 13. We do not knowingly collect any data from children.

## 6. Your Rights (GDPR / CCPA)

Since we do not collect or store any data on servers of our own, there is nothing for us to provide, delete, or correct on your behalf. Data on your device is under your control, and so are any backup files on your own NAS.

## 7. Changes to This Policy

If this policy changes, we will update the "Last updated" date at the top. Material changes will be highlighted in the app's release notes.

- **December 26, 2026:** For version 20.0. The app is now called Habayta. New: the Agenda block (calendar), the Music block, pictures for app icons, notes and tasks in backups, backup to a file you choose, import of a home screen from a file you pick, and a third action of the gestures service. Backups without a password no longer contain lock codes. Described for the first time: showing a news site inside the app, and Android's own backup.
- **December 14, 2026:** The project website now counts page visits with Cloudflare Web Analytics (section 3). Nothing changes in the app.
- **October 17, 2026:** Covers what NoveLauncher 10 adds — the optional update check, the gestures accessibility service, work profile and Private Space, wallpaper photos, the Jewish calendar's use of location, and the headphones ranking hint. Every network connection is now listed in section 3. Google Drive, OneDrive and Box, which this version does not offer, are not described.

## 8. Contact

Questions or concerns? Email us at:  **solvaris2@gmail.com**

---

By using Habayta, you confirm that you have read and understood this privacy policy.
