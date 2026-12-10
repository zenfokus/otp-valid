<div align="center">

<img src="docs/icon.png" width="96" height="96" alt="OTP Valid icon">

# OTP Valid

**A clean, folder-based two-factor authenticator for Android.**<br>
Free, open source and offline. Built on Aegis Authenticator.

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Android 6.0+](https://img.shields.io/badge/Android-6.0%2B-3DDC84.svg?logo=android&logoColor=white)](#install)
[![Latest release](https://img.shields.io/github/v/release/zenfokus/otp-valid?include_prereleases&label=release)](https://github.com/zenfokus/otp-valid/releases)

</div>

<table>
  <tr>
    <td><img src="docs/screenshots/vault.png" alt="Vault overview"></td>
    <td><img src="docs/screenshots/folder.png" alt="Accounts in a folder"></td>
    <td><img src="docs/screenshots/account-sheet.png" alt="Account sheet with next code"></td>
    <td><img src="docs/screenshots/grid.png" alt="Grid view"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/editor.png" alt="Entry editor"></td>
    <td><img src="docs/screenshots/manage-folders.png" alt="Manage folders"></td>
    <td><img src="docs/screenshots/light-vault.png" alt="Light theme"></td>
    <td><img src="docs/screenshots/lock.png" alt="Lock screen"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/import.png" alt="Import with folders"></td>
    <td><img src="docs/screenshots/import-selection.png" alt="Leave out accounts and folders"></td>
    <td><img src="docs/screenshots/import-replace.png" alt="Replace all accounts"></td>
    <td></td>
  </tr>
</table>

## Features

- **Folders**: a vault overview with pinned accounts, all accounts, "No folder"
  and your own folders. New accounts land in the folder that is open.
- **Pinned accounts** on top of the overview.
- **List and grid view**, switchable per tap.
- **Account sheet** on long press: big code, the **next code** slides in shortly
  before it changes, share as QR, copy, pin, edit, move, select.
- **Modern bottom sheets** for adding accounts (scan QR, scan image, enter
  manually) and all other options.
- **Swipe gestures**: swipe right to pin, swipe left to edit or move.
- **Search** across issuer, account name, note and folder (configurable).
- **Themes**: AMOLED, dark, light, follow system, and Material You dynamic
  colours.
- **TOTP, HOTP, Steam, Yandex and mOTP**, with SHA1, SHA256 and SHA512.
- **Encryption** with a password (AES-256-GCM, scrypt) and optional
  **biometric unlock**, auto-lock, screen capture protection, tap to reveal.
- **Backups**: automatic, versioned backups to a folder of your choice, and
  Android cloud backup.
- **Import** from Aegis, 2FAS, andOTP, Authenticator Plus, Authy, Battle.net
  Authenticator, Bitwarden, Duo, Ente Auth, FreeOTP, FreeOTP+, Google
  Authenticator, Microsoft Authenticator, OTP Auth (iOS), Proton Authenticator,
  Steam, Stratum (Authenticator Pro), TOTP Authenticator, WinAuth and plain-text
  otpauth URIs. Folders are imported too. Before importing, choose whether to
  add to the vault or replace its contents, and leave out single accounts or
  whole folders. Accounts that already exist are marked and left out by default.
- **Export** as encrypted or plain Aegis JSON, otpauth text file, or an HTML
  page with QR codes.
- **No internet permission.** Your secrets never leave the device unless you
  export them.
- **Open source** under GPL-3.0, free and without ads. The vault format stays compatible with Aegis.

## Install

1. Download `otp-valid-<version>.apk` from
   [Releases](https://github.com/zenfokus/otp-valid/releases).
2. Check the signing certificate (for example with
   `apksigner verify --print-certs`). Its SHA-256 fingerprint must be:

   ```
   fe:74:53:50:14:75:aa:15:8a:a2:07:c4:ba:91:97:90:a5:2f:25:8e:9a:55:d2:7e:ad:86:d0:5b:3f:83:61:67
   ```

3. Install the APK. Updates only install over an APK signed with the same
   certificate.

> **Before you switch:** export an encrypted backup from your current app first.
> OTP Valid has its own application ID, so it installs next to Aegis.

## Migrating from Aegis

1. In Aegis: **Settings → Import & Export → Export**, keep encryption on.
2. In OTP Valid: **Settings → Import & Export → Import from file → Aegis**,
   pick the file and enter its password.
3. Compare a few codes with Aegis before you remove it.

Folders ("groups" in Aegis), pins, notes and icons are kept.

## Build

```sh
./gradlew assembleDebug      # debug build, app ID com.zenfokus.otpvalid.debug
./gradlew assembleRelease    # release build, unsigned unless a key is configured
```

Requires JDK 21 and the Android SDK. APKs are built locally only: this
repository has no GitHub Actions workflows on purpose.

**Optional release signing.** Point the Gradle property
`otpValidKeystoreProperties` (for example in `~/.gradle/gradle.properties`) or
the environment variable `OTP_VALID_KEYSTORE_PROPERTIES` at a properties file
outside the repository:

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without it, `assembleRelease` produces an unsigned APK. Never commit the
keystore or its passwords.

## Support

OTP Valid is free and has no ads. If it is useful to you, you can buy me a
coffee on Ko-fi. The app itself has no internet access; the link opens in your
browser.

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20OTP%20Valid-6FA3D8?style=flat-square)](https://ko-fi.com/otpvalid)

## Credits & License

OTP Valid is a fork of
[Aegis Authenticator](https://github.com/beemdevelopment/Aegis) by Beem
Development and its contributors, licensed under the GNU General Public License
v3.0. The full history of Aegis is kept in this repository, and the Java package
(`com.beemdevelopment.aegis`) is kept on purpose so upstream fixes can be merged
easily.

OTP Valid is an independent project. It is not made, endorsed or supported by
Beem Development, the Aegis project or any other authenticator app, so please
don't report issues with this app to them.

`FAQ.md`, `CONTRIBUTING.md` and the files in `docs/` (except the screenshots and
the icon) come from Aegis and still describe Aegis.

This project is licensed under the GNU General Public License v3.0, the same
license as Aegis. See the [LICENSE](LICENSE) file for details. Copyright notices
of Aegis and of all its contributors are kept in the source files.

Some parts use other licenses:

- Fonts [Inter](https://rsms.me/inter/) and
  [JetBrains Mono](https://www.jetbrains.com/lp/mono/) (SIL Open Font License
  1.1, see `app/src/main/assets/fonts/`)
- [TextDrawable](app/src/main/java/com/amulyakhare/textdrawable) (MIT, see its
  `LICENSE` file)
- [TrustedIntents](app/src/main/java/info/guardianproject/trustedintents)
  (LGPL-2.1, see its `LICENSE.txt` file)
- The OTP Auth importer is an independent implementation of the file format as
  described by [decrypt-otpauth-files](https://github.com/CooperRS/decrypt-otpauth-files)
  (MIT, Copyright (c) 2017 Roland Moers). OTP Valid is not affiliated with
  OTP Auth or its developer.

The app icon is an original design. The screenshots show made-up example
accounts only.
