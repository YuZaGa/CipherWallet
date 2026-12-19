# CipherWallet

**An offline, local-only card vault for Android — Kotlin + Jetpack Compose.**

CipherWallet keeps payment cards, IDs, and secure notes encrypted on your phone. No account, no cloud sync, no telemetry, and no network permission. Everything stays on the device, behind a PIN (or strong biometrics), inside an encrypted SQLCipher database.

---

## Screenshots

Captured on a physical Android device:

| Unlock | Vault | Card detail |
|:---:|:---:|:---:|
| <img src="docs/screenshots/01-unlock.png" width="250" alt="Unlock screen" /> | <img src="docs/screenshots/02-vault.png" width="250" alt="Vault dashboard" /> | <img src="docs/screenshots/03-detail.png" width="250" alt="Card detail with flip card" /> |
| **Add item** | **Backup & recovery** | **Emergency** |
| <img src="docs/screenshots/04-add-item.png" width="250" alt="Add item screen" /> | <img src="docs/screenshots/05-backup.png" width="250" alt="Backup and recovery screen" /> | <img src="docs/screenshots/06-emergency.png" width="250" alt="Emergency screen" /> |
| **Settings** | **Decoy vault** | |
| <img src="docs/screenshots/07-settings.png" width="250" alt="Settings screen" /> | <img src="docs/screenshots/08-decoy.png" width="250" alt="Decoy vault setup sheet" /> | |

---

## Features

### Vault

- Dashboard with vault count, protection strip, card/record/due stats, and **Upcoming Dues** driven by bill and due days.
- Filter chips for **All / Cards / Records**, plus a persistent bottom nav for Vault, Emergency, and Settings.
- Item detail with a **3D flip card**, hold-to-reveal CVV, and reveal/copy for card number, CVV, and ATM PIN.
- Mark cards as paid or lost; either state clears them from Upcoming Dues. Lost-card state is stored inside the encrypted item and travels with backups.
- Add and edit cards, notes, and IDs. Cards get a dedicated form (number, holder, expiry, CVV, ATM PIN, bank, network, support phone, billing address, notes) with real validation and no invented placeholder data. Records keep dynamic fields (Text / Secret / Note).
- Delete confirmation sheets everywhere something irreversible happens.

### Security & privacy

- **6-digit PIN** setup, confirmation, change, and unlock.
- **Encrypted local database** with SQLCipher and a random 256-bit key. Every open fails closed: the app checks `PRAGMA cipher_version` and refuses to continue if the file on disk looks like plaintext SQLite.
- **PIN key wrapping:** the database key is wrapped with AES-256-GCM under an **Argon2id** key (64 MiB, 3 iterations, 1 lane, random 16-byte salt). Legacy PBKDF2 wraps are upgraded automatically on first unlock.
- **Optional decoy vault:** a second PIN opens a separate encrypted database with its own key. Enabling it turns off real-vault biometrics, the decoy shows no decoy controls, and wiping from inside the decoy only wipes the decoy.
- **Optional biometric unlock:** a per-use Keystore key bound to `BIOMETRIC_STRONG`, invalidated when biometrics change, StrongBox when available, unlocked-device required, authenticated through `BiometricPrompt.CryptoObject`. Off by default.
- **PIN attempt lockout:** 5 wrong tries trigger a 30-second lockout that doubles up to 5 minutes. Persisted across restarts and shared across both vault slots.
- **Encrypted backup and restore:** password-protected `.cwv` files through Android's file picker. Version 3 uses Argon2id + AES-256-GCM with authenticated header data, a 12-character minimum password, a 4 MiB size cap, and an explicit confirmation before replacing the vault. Legacy v2 backups still restore.
- **No network surface:** no `INTERNET` permission, cleartext traffic disabled, cloud backup and device-transfer excluded.
- **Screen protection:** `FLAG_SECURE` blocks screenshots and recents previews, and a privacy shield covers the app when it goes to the background.
- **Auto-lock:** on leaving the app and after foreground inactivity (15 s / 30 s / 1 m / 5 m). Typing on the keyboard counts as activity.
- **Clipboard hygiene:** copied values are marked sensitive on Android 13+, cleared after 15 seconds, and cleared immediately on lock or wipe.
- **Wipe:** removes encrypted database files, wrapped keys, biometric keys, and vault preferences. Wiping the real vault clears both slots; wiping the decoy clears only the decoy.
- **Hardened release build:** R8 minification and resource shrinking, `debuggable=false`, a dedicated release signing key, and arm64-v8a only.

### Emergency

- Lists the real cards from your vault with one-tap **Mark as lost / Restore card**.
- **Call support** opens the dialer with the stored bank number (disabled when no number is saved).

### Settings

- Biometric unlock toggle with enrollment prompt (real-vault biometrics are disabled while a decoy exists).
- Auto-lock interval selector.
- Decoy vault setup, PIN change, and removal — visible only from the real vault.
- Change PIN sheet with validation.
- Backup & recovery shortcut.
- Wipe vault confirmation and Lock vault now.

---

## Tech stack

- **Language:** Kotlin 2.1.21
- **UI:** Jetpack Compose (BOM `2025.06.01`), Material 3, Material Icons Extended
- **Build:** Gradle 8.11.1, Android Gradle Plugin 8.10.1, Kotlin DSL
- **Android:** minSdk 26, compileSdk / targetSdk 36, build-tools 36.1.0, JDK 17
- **Storage:** SQLCipher for Android 4.7.2 + AndroidX SQLite 2.5.2
- **Security:** Android Keystore, `BiometricPrompt` (androidx.biometric 1.1.0), Argon2id via BouncyCastle (`bcprov-jdk18on`), JVM `Cipher`
- **Architecture:** single `:app` module, manual dependency container via `AndroidViewModel`, Compose state instead of XML layouts
- **Testing:** JUnit 4 JVM tests, AndroidX instrumented tests, and GitHub Actions CI
- **No third-party networking, analytics, or crash reporting dependencies**

---

## Project structure

```text
app/src/main/java/com/cipherwallet/app/
├── MainActivity.kt        Entry point, edge-to-edge, FLAG_SECURE, lifecycle auto-lock, app shell
├── VaultViewModel.kt      UI state, navigation, unlock/lockout, vault slots, CRUD, backup orchestration
├── SecureStore.kt         Vault slots, Keystore-bound biometric key, PIN wrapping, lockout prefs
├── CredentialCrypto.kt    Pure-JVM PIN key wrapping (Argon2id + AES-256-GCM)
├── Kdf.kt                 Argon2id (BouncyCastle) + legacy PBKDF2 derivation
├── VaultDatabase.kt       SQLCipher open with fail-closed encryption verification, query/upsert/replace/wipe
├── BackupCrypto.kt        Versioned backup envelope: v3 Argon2id + AES-GCM (restores legacy v2)
├── CardItemFactory.kt     Card form validation, normalization, and item building
├── Clipboard.kt           Sensitive clipboard copy with auto-clear and immediate clear
├── Models.kt              VaultItem / VaultField serialization
├── Theme.kt               Color palette and typography tokens
├── Components.kt          Buttons, tags, chips, fields, switch, PIN pad, sheets, bottom nav
├── AuthScreens.kt         Setup + Unlock + biometric prompt helper
├── VaultScreens.kt        Vault dashboard, flip card detail, add/edit item form
└── MoreScreens.kt         Backup & recovery, Emergency, Settings, change PIN + decoy sheets
```

Resource files include the adaptive launcher icon, theme colors, and `data_extraction_rules.xml` for disabling backup/device-transfer extraction.

---

## Building

### Requirements

- JDK 17
- Android SDK with platform `android-36` and build-tools `36.1.0`
- A physical arm64 Android device or emulator for testing
- No Android Studio required; everything works from the command line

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

# JVM unit tests (crypto, backup format, card validation, lockout, KDF)
.\gradlew.bat :app:testDebugUnitTest

# Instrumented tests on a connected device or emulator
.\gradlew.bat :app:connectedDebugAndroidTest

# Install release on a connected device
adb install -r .\app\build\outputs\apk\release\app-release.apk
```

On macOS or Linux, use `./gradlew` instead of `.\gradlew.bat`.

If a debug build is already installed, uninstall it first (`adb uninstall com.cipherwallet.app`) — debug and release builds are signed with different keys.

Release signing reads `keystore.properties` from the repository root (ignored by git):

```properties
storeFile=keystore/cipherwallet-release.jks
storePassword=...
keyAlias=cipherwallet
keyPassword=...
```

If `keystore.properties` is absent, the release build produces an unsigned APK. Keep the keystore and its passwords backed up privately; losing them prevents seamless app updates.

---

## Tests & threat model

- **JVM tests** (`app/src/test`): Argon2id/PBKDF2 derivation, PIN key wrapping, backup v3 round trips and tamper cases, legacy v2 restores, card validation, lockout schedule.
- **Instrumented tests** (`app/src/androidTest`): on-device SQLCipher checks (encrypted header, no plaintext leaks, wrong-key rejection, plaintext fail-closed), real/decoy slot isolation, cross-slot PIN collision rejection, legacy PBKDF2 upgrade.
- **CI** (`.github/workflows/android.yml`): runs the JVM tests and builds the debug APK on pushes and pull requests.

The threat model, cryptographic parameters, decoy-vault behavior, and out-of-scope items are documented in [docs/THREAT_MODEL.md](docs/THREAT_MODEL.md).

---

## Status & limitations

This is a personal, offline-first project and **not** a formally audited banking product or password manager. A few things to keep in mind:

- **No PIN recovery.** Forget the 6-digit PIN and the vault key can't be unwrapped — there's no backdoor or server reset.
- **The 6-digit PIN is the offline barrier.** The UI lockout lives in app-private preferences and can be bypassed by someone with file access. Offline guessing is limited mainly by Argon2id's cost over a 10^6 PIN space. A longer passphrase option isn't implemented yet.
- **Backup password strength matters.** New backups require at least 12 characters, but the encryption is only as strong as the passphrase you choose. Legacy v2 backups with shorter passwords can still be restored.
- **Biometric unlock depends on the device.** It needs strong biometrics (`BIOMETRIC_STRONG`) and enrollment in Settings; otherwise the app stays PIN-only. Real-vault biometrics are disabled while a decoy vault is enabled, though the decoy can enroll its own.
- **The decoy vault is best-effort.** Both vaults live in the same app sandbox and storage layout. It's a local feature, not a defense against forensic analysis or a compromised OS.
- **Device security still matters.** A rooted, debug-enabled, or compromised phone can weaken the app sandbox and Keystore guarantees. There's no root detection, Play Integrity, or anti-tampering.
- **Auto-lock is a convenience layer.** Someone using your unlocked phone can see what's on screen while the app is open. It doesn't stop a malicious accessibility service or keyboard.
- **Not audited.** No third-party security review has been done.
- **Debug builds aren't hardened.** Use them only for development and testing.

---

## License

MIT — see [LICENSE](LICENSE).
