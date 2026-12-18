# CipherWallet

**Offline, local-only card vault for Android — built with Kotlin and Jetpack Compose.**

CipherWallet keeps payment cards, IDs, and secure notes encrypted on your device. No account, no cloud, no telemetry, and no network permission. The interface is a dark, high-contrast, square-cornered system with dense technical labels, monospaced data, and a single warm sand accent.

> **Project history:** started as an Expo / React Native prototype in March 2026; rewritten as a native Kotlin + Jetpack Compose app in December 2026.

---

## Screenshots

Design previews from the interactive mockup, matching the app's layout and user-facing copy. Release builds intentionally block on-device screenshots with `FLAG_SECURE`.

| Unlock | Vault | Card detail |
|:---:|:---:|:---:|
| <img src="docs/screenshots/01-unlock.png" width="240" alt="Unlock screen" /> | <img src="docs/screenshots/02-vault.png" width="240" alt="Vault dashboard" /> | <img src="docs/screenshots/03-detail.png" width="240" alt="Card detail with flip card" /> |
| **Add item** | **Backup & recovery** | **Emergency** |
| <img src="docs/screenshots/04-add-item.png" width="240" alt="Add item screen" /> | <img src="docs/screenshots/05-backup.png" width="240" alt="Backup and recovery screen" /> | <img src="docs/screenshots/06-emergency.png" width="240" alt="Emergency screen" /> |
| **Settings** | | |
| <img src="docs/screenshots/07-settings.png" width="240" alt="Settings screen" /> | | |

---

## Features

### Vault
- Dashboard with vault count, protection strip, card/record/due stats, and **Upcoming Dues** based on bill and due days
- Filter chips for **All / Cards / Records**
- Item detail with **3D flip card**, hold-to-reveal CVV, reveal/copy for card number, CVV and ATM PIN
- Mark cards as paid; due reminders clear from the dashboard
- Secure records for notes and IDs with dynamic fields (Text / Secret / Note)
- Add item flow with Card / Note / ID presets, optional billing cycle, dynamic fields, validation, and encrypted save
- Persistent bottom navigation for Vault, Emergency, and Settings
- Delete confirmation sheets

### Security & privacy
- **6-digit PIN** setup, confirmation, change, and unlock
- **Encrypted local database** (SQLCipher) with a random 256-bit database key
- **PIN key wrapping:** the DB key is wrapped with AES-256-GCM using a key derived with PBKDF2-HMAC-SHA256 (600,000 iterations)
- **Strong biometric unlock (optional):** per-use Keystore key bound to `BIOMETRIC_STRONG`, required to be unlocked-device, invalidated on biometric enrollment changes, StrongBox when available, authenticated through `BiometricPrompt.CryptoObject`; off by default until enabled in Settings
- **PIN attempt lockout:** 5 failed attempts → 30 s lockout, doubling up to 5 minutes; persisted across restarts
- **Encrypted backup & restore:** password-protected `.cwv` files written through Android's file picker; PBKDF2-HMAC-SHA256 (600k) + AES-256-GCM with authenticated header data; explicit confirmation before replacing the vault
- **No network:** no `INTERNET` permission, cleartext traffic disabled, cloud backup and device-transfer rules exclude all app data
- **Screen protection:** `FLAG_SECURE` screen-capture blocking, privacy shield when backgrounded
- **Auto-lock:** on leaving the app and after inactivity while in the foreground (15 s / 30 s / 1 m / 5 m)
- **Clipboard hygiene:** copied values marked sensitive on Android 13+ and cleared after 15 seconds
- **Wipe:** deletes local database files, wrapped keys, biometric key, and vault preferences
- **Hardened release build:** R8 minify and resource shrinking, `debuggable=false`, dedicated release signing key, arm64-v8a only

### Emergency
- Real cards from the vault with one-tap **Mark as lost / Restore card** state
- **Call support** opens the dialer with the stored bank number (no network call from the app)
- No fake "remote freeze" — freezing a card is done with the bank

### Settings
- Vault status summary (unlock mode, auto-lock, storage, cloud off)
- Biometric unlock toggle with enrollment prompt
- Auto-lock interval selector
- Change PIN sheet with validation
- Backup & recovery shortcut
- Wipe vault confirmation and Lock vault now

---

## Screens

| Screen | Purpose |
|---|---|
| Setup | Create and confirm the 6-digit PIN on first launch |
| Unlock | PIN keypad + optional biometric unlock |
| Vault | Dashboard, upcoming dues, filters, item list, add FAB |
| Item detail | Card/record details, flip card, reveal/copy, mark paid, delete |
| Add item | Build a card, secure note, or ID with dynamic fields |
| Backup & recovery | Save or restore a password-protected backup |
| Emergency | Mark a card as lost and call bank support |
| Settings | Biometric toggle, auto-lock, change PIN, backup, wipe, lock |

---

## Tech stack

- **Language:** Kotlin 2.1.21
- **UI:** Jetpack Compose (BOM `2025.06.01`), Material 3, Material Icons Extended
- **Build:** Gradle 8.11.1, Android Gradle Plugin 8.10.1, Kotlin DSL + version-free BOM setup
- **Android:** minSdk 26, compileSdk / targetSdk 36, build-tools 36.1.0, JDK 17
- **Local storage:** SQLCipher for Android 4.7.2 + AndroidX SQLite 2.5.2
- **Security:** Android Keystore, `BiometricPrompt` (androidx.biometric 1.1.0), JVM `Cipher` / `SecretKeyFactory`
- **Architecture:** single `:app` module, manual dependency container via `AndroidViewModel`, Compose state instead of XML layouts
- **No third-party networking, analytics, or crash reporting dependencies**

---

## Project structure

```text
app/src/main/java/com/cipherwallet/app/
├── MainActivity.kt        Entry point, edge-to-edge, FLAG_SECURE, lifecycle auto-lock, app shell
├── VaultViewModel.kt      UI state, navigation, unlock/lockout, CRUD, backup orchestration
├── SecureStore.kt         Keystore-bound biometric key, PIN wrapping, lockout prefs
├── VaultDatabase.kt       SQLCipher database open/query/upsert/replace/wipe
├── BackupCrypto.kt        Versioned backup envelope: PBKDF2 + AES-GCM
├── Models.kt              VaultItem / VaultField serialization + demo seed data
├── Theme.kt               Color palette and typography tokens
├── Components.kt          Buttons, tags, chips, fields, switch, PIN pad, sheets, bottom nav
├── AuthScreens.kt         Setup + Unlock + biometric prompt helper
├── VaultScreens.kt        Vault dashboard, flip card detail, item builder
└── MoreScreens.kt         Backup & recovery, Emergency, Settings, change PIN sheet
```

Resource files include the adaptive launcher icon, theme colors, and `data_extraction_rules.xml` for disabling backup/device-transfer extraction.

---

## Building

### Requirements

- JDK 17
- Android SDK with platform `android-36` and build-tools `36.1.0`
- A physical arm64 Android device or emulator for testing
- No Android Studio required; builds work from the command line

Create `local.properties` (ignored by git) with your SDK path if `ANDROID_HOME` is not set:

```properties
sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

### Commands

```powershell
# Debug build
.\gradlew.bat :app:assembleDebug

# Release build (R8, resource shrinking, arm64-v8a)
.\gradlew.bat :app:assembleRelease

# Install release on a connected device
adb install -r .\app\build\outputs\apk\release\app-release.apk
```

On macOS/Linux use `./gradlew` instead of `.\gradlew.bat`.

Release signing reads `keystore.properties` from the repository root (ignored by git):

```properties
storeFile=keystore/cipherwallet-release.jks
storePassword=...
keyAlias=cipherwallet
keyPassword=...
```

If `keystore.properties` is absent, the release build produces an unsigned APK. Keep the keystore and its passwords backed up privately; losing them prevents seamless app updates.

---

## Interactive design mockup

GitHub **does not execute arbitrary HTML, CSS, or JavaScript inside README files** — content is sanitized, so an interactive HTML mockup can't run directly inside a README. Instead, the original clickable design mockup is included at [`docs/index.html`](docs/index.html) and is ready to be served with **GitHub Pages**:

1. Push this repository to GitHub.
2. Open **Settings → Pages → Build and deployment**.
3. Choose **Deploy from a branch**, select branch `master` and folder `/docs`, then save.
4. Open `https://<your-github-username>.github.io/<repo-name>/`.

The mockup is self-contained (inline CSS/JS, live screen inspector, clickable flows for all screens) and works without external assets. GitHub README can still embed normal images, GIFs, and links — those can point at `docs/screenshots/` once captured.

---

## Status & limitations

This is a personal, offline-first project and **not** a formally audited banking or password-manager product. Keep these points in mind:

- **No PIN recovery:** forgetting the 6-digit PIN means the vault key cannot be unwrapped; there is no backdoor or server recovery.
- **Backup password strength matters:** encrypted backups are only as strong as the passphrase chosen for them.
- **Biometric unlock depends on the device:** it requires strong biometrics (`BIOMETRIC_STRONG`) and enrollment in Settings. Devices without it remain PIN-only.
- **Device security still matters:** a rooted, debug-enabled, or compromised device can weaken app sandbox and Keystore guarantees. This app does not include root detection, Play Integrity, or anti-tampering.
- **Auto-lock is a convenience layer:** if someone has your unlocked device while the app is open and you are actively using it, they can see what is on screen.
- **Release vs debug:** debug builds are not hardened and are intended only for development/testing.

---

## License

Personal project. No open-source license is granted unless added explicitly.
