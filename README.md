<img align="left" width="80" height="80" src="app/src/main/res/drawable/app_icon.png" alt="App icon">

# AuthFolder (working title)

<br>

> **Placeholder name.** "AuthFolder" and the package ID
> `com.zenfokus.authfolder` are working titles until a final app name is
> chosen.

AuthFolder is a free and open source two-factor authentication (2FA) app for
Android with HOTP and TOTP support. The goal is a clean interface with folders
for organizing tokens.

## Based on Aegis Authenticator

This app is a fork of
[Aegis Authenticator](https://github.com/beemdevelopment/Aegis) by Beem
Development and its contributors, licensed under the GNU General Public License
v3.0. The full history of Aegis is kept in this repository.

It is an independent project. It is not made, endorsed or supported by Beem
Development or the Aegis project, so please don't report issues with this app
to them.

### Changes compared to Aegis

- Own app name (placeholder) and application ID, so it can be installed next to
  Aegis.
- Own placeholder icon (a folder with a keyhole) instead of the Aegis logo.
- The About screen links to this repository and no longer routes support mail,
  website visits or store ratings to Beem Development. The original authors are
  still credited there.
- Aegis store listing (`metadata/`), donation links and Crowdin configuration
  removed.

The vault format, the importers and the export format stay compatible with
Aegis. The Java package (`com.beemdevelopment.aegis`) is kept on purpose, so
upstream fixes can be merged easily.

`FAQ.md`, `CONTRIBUTING.md` and the files in `docs/` come from Aegis and still
describe Aegis.

## Building

```sh
./gradlew assembleDebug
```

Requires JDK 21 and the Android SDK.

## License

This project is licensed under the GNU General Public License v3.0, the same
license as Aegis. See the [LICENSE](LICENSE) file for details.

Copyright notices of Aegis and of all its contributors are kept in the source
files.

A couple of libraries vendored in the repository are licensed under a different
license:

- [TextDrawable](app/src/main/java/com/amulyakhare/textdrawable) (MIT, see its
  `LICENSE` file)
- [TrustedIntents](app/src/main/java/info/guardianproject/trustedintents)
  (LGPL-2.1, see its `LICENSE.txt` file)
