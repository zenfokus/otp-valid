OTP Valid is an authenticator app. It is built to keep your accounts on your
device and nowhere else.

## What the app stores

- Your accounts (secrets, names, icons, folders) are kept in a vault on your
  device. With a password set, the vault is encrypted and only you can unlock
  it, with your password or biometrics.
- Your settings are stored on your device.

## What the app sends

OTP Valid has no analytics, no ads, no tracking and no account. It never sends
your vault or your codes to anyone.

The app connects to the internet in two cases only, both over HTTPS and to
GitHub only:

- **Icon pack:** when you tap to download the optional
  [aegis-icons](https://github.com/aegis-icons/aegis-icons) icon pack.
- **Updates** (the APK from GitHub only; store versions have no updater): the
  app asks once whether it may check for updates. Only if you agree, it asks
  GitHub for the latest OTP Valid release at most once a day, when you open the
  app. You can also check by hand in the settings or on the About page, and turn
  the automatic check off at any time. The request contains nothing about you
  or your vault. A new version is only downloaded when you tap Update, is
  checked against its published checksum and the OTP Valid signing key, and is
  only installed after you confirm it in the Android installer.

GitHub sees your IP address and what was requested, as with any download. See
[GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).

Links to GitHub and Ko-fi in the app open in your browser. The app itself sends
nothing when you tap them.

## Backups

- Automatic backups are written only to a folder you choose.
- Android cloud backup is off by default. If you turn it on, a copy of your
  vault (encrypted if you use a password) is included in your device backup,
  which Google or your device maker stores according to your device settings.
- Exports are written only where you save them. Unencrypted exports contain your
  secrets in plain text; keep them safe.

## Permissions

- Camera: to scan QR codes. Images are processed on the device and not saved.
- Internet: only for the optional icon pack download and the update check
  described above.
- Install apps (GitHub build only): to install an update after you confirm it.
- Biometrics: to unlock the vault, if you turn it on.
- Notifications and vibration: for lock and code feedback.

## This website

This website is hosted on GitHub Pages. It uses no cookies, no analytics and no
tracking, and loads no fonts or scripts from other servers. When you open a page,
GitHub processes your IP address and the usual request data to deliver it and to
keep the service secure. The domain otp-valid.com is served through Cloudflare,
which processes the same request data to deliver the site over HTTPS. See
[GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement)
and [Cloudflare's privacy policy](https://www.cloudflare.com/privacypolicy/).

The live demo on the start page runs entirely in your browser. All accounts and
codes in it are made up.

## Contact

Questions or problems: open an issue on
[GitHub](https://github.com/zenfokus/otp-valid/issues).

OTP Valid is based on [Aegis Authenticator](https://github.com/beemdevelopment/Aegis)
and is licensed under the GPLv3.
