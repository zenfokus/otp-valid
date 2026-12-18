<div align="center">

<img src="docs/brand/hero.png" alt="OTP Valid: two-factor codes, neatly in folders" width="100%">

<br>

<a href="https://github.com/zenfokus/otp-valid/releases/latest"><img src="https://img.shields.io/badge/Download%20APK-6FA3D8?style=for-the-badge&logo=android&logoColor=white" alt="Download APK" height="40"></a>&nbsp;
<a href="https://ko-fi.com/otpvalid"><img src="https://img.shields.io/badge/Support%20on%20Ko--fi-1C1F22?style=for-the-badge&logo=kofi&logoColor=white" alt="Support on Ko-fi" height="40"></a>

**[otp-valid.com](https://otp-valid.com)** · [Help](https://otp-valid.com/docs/) · [Deutsch](https://otp-valid.com/de/)

[![Release](https://img.shields.io/github/v/release/zenfokus/otp-valid?include_prereleases&label=release&color=6FA3D8)](https://github.com/zenfokus/otp-valid/releases)
[![Android 6.0+](https://img.shields.io/badge/Android-6.0%2B-3DDC84?logo=android&logoColor=white)](#install)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

</div>

<br>

<p align="center">
<img src="docs/brand/features.png" width="100%" alt="Folders, pinned accounts, next code, bottom sheets, swipe gestures, search, themes, encryption, backups, import from many apps, offline first, open source">
</p>

<br>

<p align="center"><img src="docs/brand/show-vault.png" width="100%" alt="Everything in its place: pinned accounts, all accounts and your own folders on one screen"></p>
<p align="center"><img src="docs/brand/show-account-sheet.png" width="100%" alt="The next code, before you need it"></p>
<p align="center"><img src="docs/brand/show-import-selection.png" width="100%" alt="Bring your codes with you: import with folders, add or replace, leave out accounts or folders"></p>
<p align="center"><img src="docs/brand/show-light-account-sheet.png" width="100%" alt="Dark, light or Material You"></p>

<br>

<details>
<summary><b>More screenshots</b></summary>
<br>
<p align="center">
<img src="docs/brand/phone-folder.png" width="200">
<img src="docs/brand/phone-grid.png" width="200">
<img src="docs/brand/phone-add-account.png" width="200">
<img src="docs/brand/phone-editor.png" width="200">
<img src="docs/brand/phone-manage-folders.png" width="200">
<img src="docs/brand/phone-lock.png" width="200">
</p>
</details>

<details>
<summary><b>All supported import sources</b></summary>
<br>
Aegis, 2FAS, andOTP, Authenticator Plus, Authy, Battle.net Authenticator, Bitwarden, Duo, Ente Auth, FreeOTP, FreeOTP+, Google Authenticator, Microsoft Authenticator, OTP Auth (iOS), Proton Authenticator, Steam, Stratum (Authenticator Pro), TOTP Authenticator, WinAuth and plain-text otpauth URIs.

Export as encrypted or plain Aegis JSON, otpauth text file, or an HTML page with QR codes. TOTP, HOTP, Steam, Yandex and mOTP with SHA1, SHA256 and SHA512.
</details>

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

> **New application ID since 1.2.0:** OTP Valid is now `com.zenfokus.otpvalid`.
> Older versions have a different application ID and cannot be updated to it.
> Export an encrypted backup from the old version, install 1.2.0 and import the
> backup. Then uninstall the old version.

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
./gradlew assembleGithubDebug     # debug build, app ID com.zenfokus.otpvalid.debug
./gradlew assembleGithubRelease   # release build, unsigned unless a key is configured
```

There are two flavors: `github` is the APK of the GitHub releases and updates
itself. `store` (e.g. `assembleStoreRelease`) is for app stores that deliver
updates themselves: it has no updater and no permission to install packages.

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

Without it, the release build produces an unsigned APK. Never commit the
keystore or its passwords.

## Privacy

OTP Valid sends no analytics. The internet permission is used for two things
only, both over HTTPS and to GitHub only:

- the optional [aegis-icons](https://github.com/aegis-icons/aegis-icons) pack,
  downloaded when you tap to get it;
- the update check of the GitHub build: off until you agree to it, then at
  most once a day when you open the app, or when you tap “Check for updates”.
  Updates are only installed after you confirm them, and only if they are
  signed with the OTP Valid key.

Details are in [PRIVACY.md](PRIVACY.md).

## Support

OTP Valid is free and has no ads. If it is useful to you, you can buy me a
coffee on Ko-fi. The link opens in your browser.

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20OTP%20Valid-6FA3D8?style=flat-square)](https://ko-fi.com/otpvalid)

## Credits & License

OTP Valid is developed by [zenfokus](https://otp-valid.com). It is a fork of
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

The optional aegis-icons pack is not part of this app. It is downloaded from the
aegis-icons project on request; its icons are licensed by their sources as listed
there, logos are trademarks of their owners, and the project is not affiliated
with OTP Valid.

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
- [EFF's Long Wordlist](https://www.eff.org/dice) (`app/src/main/res/raw/eff_large_wordlist.txt`,
  [CC-BY 3.0](https://creativecommons.org/licenses/by/3.0/), Electronic Frontier Foundation)

The app icon is an original design. The screenshots show made-up example
accounts only.
