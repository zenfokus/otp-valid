# Privacy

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

The app connects to the internet in one case only: when you tap to download the
optional [aegis-icons](https://github.com/aegis-icons/aegis-icons) icon pack.
The pack is then downloaded over HTTPS from GitHub. GitHub sees your IP address
and that the file was requested, as with any download. See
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
- Internet: only for the optional icon pack download described above.
- Biometrics: to unlock the vault, if you turn it on.
- Notifications and vibration: for lock and code feedback.

## Contact

Questions or problems: open an issue on
[GitHub](https://github.com/zenfokus/otp-valid/issues).

OTP Valid is based on [Aegis Authenticator](https://github.com/beemdevelopment/Aegis)
and is licensed under the GPLv3.
