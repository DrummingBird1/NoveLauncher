# Play Console answers for 20.0.0

The exact answers to enter, form by form. Tick each line as it is saved in the
Console. Why each answer is right is in
[PLAY_POLICY_NOTES.md](PLAY_POLICY_NOTES.md); the store texts are in
[STORE_LISTING.md](STORE_LISTING.md) and its six translations.

Entering these, uploading, and pressing **Send for review** are the owner's
actions.

## Before anything else

- [ ] The GitHub repository is renamed, and
      <https://drummingbird1.github.io/Habayta/privacy.html> opens. The old site
      address does not forward to the new one.
- [ ] `grep -rn "20.0-COND" README.md ROADMAP.md docs assets` finds nothing except this line:
      every line marked that way is either true (remove the mark) or deleted.
- [ ] Screenshots, icon and banner of 20.0 are ready.
- [ ] The bundle of 20.0.0 (`versionCode` 16) is on the **Internal testing** track.
- [ ] The accessibility video is recorded from that Play-installed build (below).

## 1. Store listing

- [ ] App name, short description, full description and release notes: seven
      languages, from the text blocks in `STORE_LISTING*.md`.
- [ ] Category **Personalization**. Contains ads: **No**.
- [ ] The full description shows the accessibility paragraph in **every**
      language. Its absence is why the submission of 2026-11-23 was rejected.

## 2. App content

| Form | Answer |
|---|---|
| Privacy policy | `https://drummingbird1.github.io/Habayta/privacy.html` |
| Ads | **No**, the app has no ads |
| App access | **All functionality is available without special access** (no account, no login) |
| Content rating | Answers in [CHECKLIST.md](CHECKLIST.md), "Content rating answers" |
| Target audience | **13-15, 16-17, 18 and over**. Not designed for children |
| News app | **No**. A launcher with one optional page of RSS headlines; news is not its purpose |
| Advertising ID | **No**, the app does not use it |
| Government app | **No** |
| Financial features | **None** |
| Health features | **None** |

- [ ] All ten saved.

## 3. Accessibility API declaration

The use changed (a third action, a new name), so the old declaration and video
do not cover 20.0. Send a new one.

- [ ] **Is the app an accessibility tool?** No.
- [ ] **Why does the app use the API?** App functionality. Nothing else is ticked.
- [ ] **Does the app collect or share personal or sensitive data through the API?** No.
- [ ] **Describe the use**, paste:

```text
Habayta is a home-screen launcher. Its optional "Habayta gestures" accessibility service performs exactly three global actions, and only when the user makes a gesture on the launcher's home screen that the user has set to do that action: turn the screen off (GLOBAL_ACTION_LOCK_SCREEN), open the notification shade (GLOBAL_ACTION_NOTIFICATIONS) and open quick settings (GLOBAL_ACTION_QUICK_SETTINGS). The service is declared with canRetrieveWindowContent="false" and isAccessibilityTool="false". It ignores every accessibility event, and never reads, stores or transmits data. It is off by default. The user turns it on in Android's Accessibility settings after an explanation in the app, and the rest of the launcher works without it.
```

- [ ] **Why no other API is enough**, paste if asked:

```text
Device administrator rights would be a much broader grant for turning the screen off, and would block fingerprint unlock. Android has no public API for opening the notification shade or quick settings. Without the service the launcher tries the status bar service under the normal EXPAND_STATUS_BAR permission, which some manufacturers block.
```

- [ ] **Video**: unlisted link, portrait, about a minute, slow enough to read
      every line. In this order:
  1. Open Habayta on the home screen.
  2. Settings → Gestures → choose "screen off" for a gesture. The explanation
     opens; leave it on screen long enough to read.
  3. **Cancel**: the gesture is not changed.
  4. Choose it again → **Open accessibility settings** → go back without turning
     the service on.
  5. Make the gesture on the home screen: the same explanation opens. Continue,
     and turn "Habayta gestures" on in Android's settings.
  6. Make the gesture: the screen turns off. Then show a gesture that opens
     notifications and one that opens quick settings.

## 4. `QUERY_ALL_PACKAGES` declaration

- [ ] **Core purpose**: launcher, or the closest option offered (device search).
- [ ] **Describe the use**, paste:

```text
Habayta is a home-screen launcher: it declares the HOME intent category and is meant to be the default home app. Its core purpose is to show, search, organise and open the apps installed on the phone, so it must see all of them: the app drawer, folders and search cover every app; the Statistics page needs the name and icon of every app that was used, also those without a launcher icon; app lock and hidden apps let the user pick any installed app; and installed icon packs are found by several different conventions. The list of installed apps is never uploaded to us, sold, or used for advertising or analytics.
```

## 5. Data safety

Google asks about data that is **sent off the phone**, to anyone. Data that is
read and used only on the phone is not declared.

- [ ] **Does your app collect or share any of the required user data types?** Yes.
- [ ] **Is all of the user data collected by your app encrypted in transit?** Yes.
- [ ] **Account creation**: my app does not allow users to create an account.
- [ ] **Can users sign in with accounts created outside the app?** No.
- [ ] **Can users ask for their data to be deleted?** Leave unanswered (optional):
      we hold nothing.
- [ ] **Data types**: tick only **Location → Approximate location**, and answer:

| Question | Answer |
|---|---|
| Collected, shared, or both | **Both** |
| Processed ephemerally | **No** |
| Required or optional | **Optional**, users can choose |
| Why collected | **App functionality** |
| Why shared | **App functionality** |

- [ ] Everything else stays unticked. If the form or a reviewer asks:

| Data | Why it is not declared |
|---|---|
| Calendar | New in 20.0. Read for the agenda block, on the phone only |
| Music that is playing | New in 20.0. Read for the music block, on the phone only |
| Installed apps, app activity | Read and used on the phone only, apart from the backup question below |
| Contacts | Read on the phone only, if the user allows it in Android's settings |
| Photos | Only pictures the user picks; kept on the phone, apart from the backup question below |
| Web browsing | Links and the news site page open the publisher's own site |

**Open question for the owner: backups to the user's own NAS.** They can carry
notes, tasks, lists of apps and icon pictures to a server the user owns. We never
receive them, and until now they were not declared. Google's definition of
"collected" is leaving the device, and we found no exception for the user's own
server. The careful answer, in line with the decision about location, is to also
tick **App activity → Other user-generated
content**: collected yes, shared no, not ephemeral, optional, app functionality.

- [ ] Decided: ☐ stay with "not declared" ☐ declare it as above.

## 6. Notes for the reviewer (only if asked)

Usage access, notification access, calendar, location and Private Space have no
form of their own. Ready text for each is in
[PLAY_POLICY_NOTES.md](PLAY_POLICY_NOTES.md), sections 3 to 8.

## 7. Last look

- [ ] The name is Habayta in the listing, in the app and on the policy page.
- [ ] Listing, declaration, video, in-app explanation and policy all say **three**
      actions.
- [ ] **Managed publishing** is set the way the owner wants: when it is off, an
      approved release goes live by itself.
- [ ] Send for review.
