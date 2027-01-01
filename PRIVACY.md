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

The app connects to the internet only in these cases, all over HTTPS:

- **Icon pack:** when you tap to download the optional
  [aegis-icons](https://github.com/aegis-icons/aegis-icons) icon pack from
  GitHub.
- **Updates** (the APK from GitHub only; store versions have no updater): the
  app asks once whether it may check for updates. Only if you agree, it asks
  GitHub for the latest OTP Valid release at most once a day, when you open the
  app. You can also check by hand in the settings or on the About page, and turn
  the automatic check off at any time. The request contains nothing about you
  or your vault. A new version is only downloaded when you tap Update, is
  checked against its published checksum and the OTP Valid signing key, and is
  only installed after you confirm it in the Android installer.
- **WebDAV cloud sync (optional):** only if you configure a WebDAV server,
  the app connects directly to that server over HTTPS using system certificates.

GitHub sees your IP address and what was requested, as with any download. See
[GitHub's privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).

Links to the OTP Valid website, GitHub and Ko-fi in the app open in your
browser. The app itself sends nothing when you tap them.

## Backups

- Automatic backups are written only to a folder you choose.
- Android cloud backup is off by default. If you turn it on, a copy of your
  vault (encrypted if you use a password) is included in your device backup,
  which Google or your device maker stores according to your device settings.
- Exports are written only where you save them. Unencrypted exports contain your
  secrets in plain text; keep them safe.

## Cloud sync (optional)

- Cloud sync is off by default and has no servers of its own.
- When enabled, two-way cloud sync reads and writes only the encrypted vault file
  either via your cloud provider app (Android Storage Access Framework) or
  directly on a **WebDAV server** you configure. Joining from another device
  also only reads and merges that encrypted file.
- Plaintext passwords and unwrapped encryption keys are not uploaded.
  The encrypted file contains password-protected key slots and your recovery
  slot (if set). It opens with your backup password if set, otherwise your vault
  password, or with your recovery passphrase. Anyone with the file and one of
  these credentials can open the vault.
- **WebDAV security and data handling:**
  - Connections use **HTTPS only** with **system certificates only** (no
    self-signed certificates or custom certificate pins) and no redirects.
  - Only servers that return **strong ETags** are accepted for conflict
    detection; servers without strong ETags are rejected.
  - An **app password** (e.g. a Nextcloud app password) is recommended instead
    of your main account password.
  - WebDAV credentials are encrypted locally with your vault's Master Key
    (AES-256-GCM) and are **not** included in Android backups.
  - **Important:** The WebDAV target URL (`pref_sync_uri`) is stored
    unencrypted in app preferences and may be included in Android cloud backups
    if enabled. Never enter credentials in the WebDAV URL.
  - **Residual risk:** While the vault is unlocked and syncing, WebDAV
    credentials temporarily reside in memory (JVM heap).
- Your cloud or WebDAV provider sees the encrypted file, its size, timestamps,
  your IP address, and (for WebDAV) your username, according to its privacy
  policy.

The storage provider may retain older versions that still open with the old
password. Disabling sync, disabling encryption, and changing the sync target
do not delete the cloud file. Delete old files and version history at the
storage provider when needed.

## Permissions

- Camera: to scan QR codes. Images are processed on the device and not saved.
- Internet: only for the optional icon pack download, the update check, and
  optional WebDAV cloud sync described above.
- Install apps (GitHub build only): to install an update after you confirm it.
- Biometrics: to unlock the vault, if you turn it on.
- Notifications and vibration: for lock and code feedback.

## Contact

Questions or problems: open an issue on
[GitHub](https://github.com/zenfokus/otp-valid/issues).

OTP Valid is based on [Aegis Authenticator](https://github.com/beemdevelopment/Aegis)
and is licensed under the GPLv3.
