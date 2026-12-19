# CipherWallet Threat Model

## Scope

CipherWallet is an offline, local-only Android card vault (Kotlin + Jetpack Compose, minSdk 26).
This document describes what the app is designed to protect, which attackers it cares about, what
it deliberately does not defend against, and how the dangerous parts are verified.

## Assets

- Payment card numbers, expiry dates, CVVs, ATM PINs, cardholder names, billing addresses, notes.
- Secure records / IDs with arbitrary fields.
- The 256-bit key that encrypts the SQLCipher database.
- Vault PINs and the wrapped-key records stored in app preferences.

## Adversaries and defenses

| Threat | Defense | Where it lives |
| --- | --- | --- |
| Stolen / briefly unlocked phone | 6-digit PIN or strong biometric prompt on launch; auto-lock after 15s / 30s / 1m / 5m of background time or foreground inactivity; manual lock | `VaultViewModel`, `MainActivity`, `SecureStore` |
| App switcher / screenshots / screen recording | `FLAG_SECURE` on the window; opaque privacy shield on `ON_STOP` before the snapshot is taken | `MainActivity` |
| Device file extraction / backup / ADB backup | SQLCipher-encrypted database, DB key wrapped with Argon2id + AES-256-GCM, Android Keystore for biometric material, `allowBackup=false`, cloud backup and device transfer excluded | `VaultDatabase`, `SecureStore`, `CredentialCrypto`, `data_extraction_rules.xml` |
| Cloud / server breach | No `INTERNET` permission in the merged manifest, cleartext traffic disabled, no networking, analytics, or crash-reporting dependencies | `AndroidManifest.xml`, `app/build.gradle.kts` |
| Third-party SDK snooping | No third-party SDKs except SQLCipher (local database), BouncyCastle (local Argon2id), AndroidX/Compose, and AndroidX Biometric | `app/build.gradle.kts` |
| Clipboard leak | Copied values marked `EXTRA_IS_SENSITIVE` on Android 13+, auto-cleared after 15 seconds, cleared immediately on lock and wipe | `Clipboard.kt` |
| Offline brute force of a stolen key blob | Argon2id (64 MiB, t=3, p=1) for PIN key wrapping; legacy PBKDF2 wraps are upgraded on first successful unlock; cross-slot PIN collisions rejected | `Kdf.kt`, `CredentialCrypto.kt`, `SecureStore.kt` |
| Weak encryption silently falling back to plaintext | SQLCipher is a pinned dependency; at open time the app checks `PRAGMA cipher_version` and refuses to initialize if the database file starts with the plaintext `SQLite format 3` header | `VaultDatabase.kt` |
| PIN guessing at the UI | 5 failed attempts trigger a 30s lockout that doubles to a 5-minute cap and persists across restarts; one shared counter across vaults | `SecureStore.kt`, `LockoutPolicy`, `VaultViewModel` |
| Physical coercion | Optional decoy vault: a second PIN opens a separate encrypted database with its own key. The decoy has the same UI and no decoy-management UI while unlocked. Enabling a decoy disables real-vault biometrics so a forced fingerprint cannot open the real vault. Wipe inside the decoy only destroys the decoy. | `SecureStore.kt`, `VaultViewModel.kt`, `MoreScreens.kt` |
| Backup file tampering / offline guessing | Versioned `.cwv` envelope, Argon2id KDF, AES-256-GCM with header AAD, parameter bounds, 4 MiB input cap, minimum 12-character backup password on creation, confirmation before overwrite | `BackupCrypto.kt`, `MoreScreens.kt` |
| Accidental data loss / lost device | No account recovery by design; the only recovery path is a user-created encrypted backup. Lost-card flags travel inside the encrypted vault and backups. | `BackupCrypto.kt`, `Models.kt` |

## Cryptographic details

- **Database:** SQLCipher for Android 4.7.2 (`net.zetetic:sqlcipher-android`), random 256-bit key,
  opened with `SupportOpenHelperFactory(passphrase)`. Fail-closed verification on every open.
- **PIN key wrapping:** Argon2id (version 0x13, 64 MiB memory, 3 iterations, parallelism 1) derives a
  256-bit KEK from a random 16-byte salt; the DB key is wrapped with AES-256-GCM (128-bit tag).
  Key-wrap records store the KDF name and parameters so future cost increases can be migrated.
- **Legacy compatibility:** Old PBKDF2-HMAC-SHA256 (600k) key wraps are unwrapped once and
  transparently re-wrapped with Argon2id. Old backup format v2 (PBKDF2 + AES-256-GCM) still restores.
- **Backup format v3:** Argon2id (same parameters) + AES-256-GCM. AAD binds the format, version, KDF
  name, and KDF parameters. Decrypt enforces bounds on KDF parameters, IV/salt lengths, and total size.
- **Biometric:** Per-slot AES-256 Keystore key generated with `setUserAuthenticationRequired(true)`,
  `setInvalidatedByBiometricEnrollment(true)`, `setUnlockedDeviceRequired(true)` (API 28+),
  StrongBox when available, and `AUTH_BIOMETRIC_STRONG` with a per-use `CryptoObject`.
- **Lockout:** `LockoutPolicy.delaySeconds` returns 0 for attempts 0–4, then 30s, 60s, 120s, 240s,
  capped at 300s. Persisted in app-private `SharedPreferences`.

## Vault slots and decoy design

- `VaultSlot.REAL` uses `cipherwallet.db` and the un-prefixed preferences; `VaultSlot.DECOY` uses
  `cipherwallet_decoy.db` and `decoy_`-prefixed preferences with a separate Keystore alias.
- Unlock checks both slots whenever a decoy exists so a wrong PIN does not trivially distinguish
  "no such vault" from "wrong PIN for the other vault" by work performed.
- A decoy PIN cannot equal the real PIN (and vice versa); PIN changes enforce the same rule.
- When a decoy exists, biometric unlock for the real vault is disabled and its Keystore entry removed.
  The decoy may enroll biometrics separately.
- From inside the real vault, Settings exposes "Decoy vault" management. From inside the decoy, that
  row is absent and Settings looks identical to a single-vault install.
- Wipe in the real vault deletes both slots. Wipe in the decoy deletes only the decoy and returns to
  the unlock screen (or setup if no real vault exists).

## What is explicitly out of scope

- Compromised OS, rooted device with kernel hooks, malicious accessibility service, or a
  government-grade hardware attack. Root detection, Play Integrity, and anti-tampering are not included.
- A determined attacker with app-private file access can bypass the
  UI attempt counter by editing `SharedPreferences` before brute-forcing the wrapped key offline. The
  actual offline barrier is the Argon2id cost plus the 6-digit PIN space (10^6). A 6-digit PIN is a
  usability tradeoff, not a high-entropy password. Use a device with strong biometrics and a strong
  backup passphrase.
- Notification shade / lock screen interactions while the device is unlocked and the app is active.
- Keystore behavior on devices without hardware-backed key storage or StrongBox.
- Recovery of a forgotten PIN or lost backup password: neither is possible by design.
- Malicious accessibility services, screen readers, or keyboards reading what is on screen while unlocked.
- Side-channel attacks against the decoy unlock path beyond equalizing KDF work: storage layout
  (two database files exist), timing noise from I/O, and forensic analysis of flash wear are not defended.
- Data remanence guarantees on flash storage after wipe: files and keys are deleted, but the app
  does not attempt secure erasure of flash blocks.

## Plaintext data stored outside the encrypted database

- `cipherwallet_prefs` (app-private): KDF salt, parameters, IV, wrapped DB key (useless without PIN),
  biometric-wrapped key blob + IV, failed-attempt counter and lockout timestamp, auto-lock interval,
  last backup date label. No card data or PINs are stored in plaintext.
- Keystore entries hold biometric-bound keys only; they never contain the raw DB key.
- Lost-card flags now live on each encrypted `VaultItem` (`lost` field). Older installs that stored
  lost IDs in plaintext preferences are migrated once and the plaintext key is removed.

## Verification

Automated tests live in:

- `app/src/test/java/com/cipherwallet/app/` (JVM):
  - `KdfTest` — Argon2id determinism, salt/PIN sensitivity, parameter bounds, legacy PBKDF2.
  - `CredentialCryptoTest` — Argon2 wrap/unwrap, wrong PIN, tampered ciphertext, invalid params,
    legacy PBKDF2 record compatibility.
  - `BackupCryptoTest` — v3 round trip with all card fields and `lost` flag, wrong password, tampered
    ciphertext/params/version/KDF, legacy v2 restore, minimum password length, malformed/oversized input.
  - `CardItemFactoryTest` — no fabricated placeholder card data, validation, normalization, network detection.
  - `LockoutPolicyTest` — lockout schedule and cap.
- `app/src/androidTest/java/com/cipherwallet/app/` (instrumented, requires a device/emulator):
  - `VaultDatabaseTest` — SQLCipher reports a version, on-disk file has no plaintext SQLite header,
    no plaintext card number/title in the database or companions, wrong key fails, plaintext file
    fails closed, correct key reopens.
  - `SecureStoreTest` — real/decoy independent unlock, cross-slot PIN collision rejection, legacy
    PBKDF2 upgrade to Argon2id, wipe-all across slots.

CI (`.github/workflows/android.yml`) runs JVM unit tests and builds the debug APK on every push/PR.
Instrumented tests require a connected device or emulator (`./gradlew :app:connectedDebugAndroidTest`).
