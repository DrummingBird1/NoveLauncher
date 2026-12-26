# Security Policy

## Reporting a vulnerability

Please report security issues **privately** to **solvaris2@gmail.com**, or
through GitHub's
[private vulnerability reporting](https://github.com/DrummingBird1/Habayta/security/advisories/new).
Don't open a public issue for a security problem.

Include what you found, how to reproduce it, and the app version. You'll get
an acknowledgement as quickly as possible — this is a small project, so
please allow a reasonable window before disclosing publicly.

## Supported versions

Only the latest release receives fixes.

| Version | Supported |
|---------|-----------|
| 20.0.x  | ✅ |
| < 20.0 (NoveLauncher) | ❌ |

## What this app's security model actually promises

Being precise here matters more than sounding impressive:

**App lock, the launcher lock, the Personal Zone and hidden apps are a deterrent, not a
sandbox.** They intercept launches that go through Habayta. A "locked"
app is still reachable from recents, notifications, another launcher, ADB,
app links or the assistant. This is inherent to every third-party launcher —
no launcher can provide OS-level isolation. For real isolation, use Android's
built-in Work Profile or Private Space (Android 15+) — Habayta shows both,
but the isolation itself comes from Android.

Reports that a locked app can be opened by one of those routes are therefore
**expected behaviour**, not vulnerabilities.

## What is genuinely protected

- **Credentials**: PINs, passwords and patterns are hashed with
  PBKDF2-HMAC-SHA256, each with its own random salt. Values from older
  versions are migrated on the first successful verification.
- **Changing a lock**: a lock that is set can only be changed or removed after
  entering its code, or with the phone's own lock. Restoring a backup never
  removes or replaces it.
- **Brute force**: failed attempts and an exponential lockout are persisted,
  so force-stopping the app does not reset them.
- **At rest**: security and backup settings are encrypted with AES-256-GCM
  via the Android Keystore before being written to disk.
- **Portable backups**: exports can be wrapped in PBKDF2-derived AES-256-GCM
  so they can be restored on another device without exposing their contents.
  Without a password, lock codes are left out, and with a Personal Zone PIN so
  are its notes, tasks and the names and pictures of its apps. The NAS password is always
  stripped from exports.
- **Launcher lock**: off by default. If its code is forgotten, the phone's own
  lock opens it.
- **Auto-backup exclusions**: credential storage, the NAS settings and the local
  database (usage, notes, tasks) are excluded from Android's cloud auto-backup.
  Settings, home layouts and chosen pictures are included.
- **Transport**: NAS/WebDAV backups are HTTPS-only and refuse plaintext
  endpoints.
- **Least access**: the optional gestures accessibility service is declared
  without window-content access and performs only three global actions (screen
  off, notifications, quick settings).
- **Imported files**: a home screen backup from another launcher is treated as
  untrusted. It is read on the phone, and a file that doesn't look right is refused.

Findings that weaken any of the above **are** in scope, and are appreciated.
