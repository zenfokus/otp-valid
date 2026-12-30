# FAQ

## General

### How can I contribute?

There are lots of ways! Please refer to our [contributing
guide](https://github.com/beemdevelopment/Aegis/blob/master/CONTRIBUTING.md).

### Why is the latest version not on F-Droid yet?

We don't release new versions of Aegis on F-Droid ourselves. Once we've released
a new version on GitHub, F-Droid will usually kick off their automatic build
process a day later and publish the app to their repository a couple of days
afterwards. It can sometimes take up to a week for a new version to appear on
F-Droid.

### Can you port Aegis to iOS/Windows/MacOS/Browser Extension?

We don't have plans to port Aegis to other platforms.

### Can you add support for Autofill?

On Android, only one app can be active in the Autofill slot at a time, and since
this is typically occupied by the password manager, we don't see much value in
adding support for this feature in Aegis.

### What is the difference between exporting and backing up?

Exporting is done manually and backups are done automatically. The format of the
vault file is exactly the same for both.

## Security

### I can no longer use biometrics to unlock the app. What should I do?

If you could previously unlock Aegis with biometrics, but suddenly can't do so
anymore, this is probably caused by a change made to the security settings of
your device. The app will tell you when this happened in most cases. To resolve
this, unlock the app with your password, disable biometric unlock in the
settings of Aegis and re-enable it.

### Why does Aegis keep prompting me for my password, even though I have enabled biometric authentication?

You're probably encountering the password reminder. Try entering your password
to unlock the vault once. After that, Aegis will prompt for biometrics by
default again until it's time for another password reminder.

Since forgetting your password will result in loss of access to the contents of
the vault, __we do NOT recommend disabling the password reminder__.

### Aegis uses SHA1 for most/all of my tokens. Isn't that insecure?

The hash algorithm is imposed by the service you're setting up 2FA for (e.g.
Google, Facebook, GitHub, etc). There is nothing we can do about that. If we
were to change this on Aegis' end, the tokens would stop working. Furthermore,
when using SHA1 in an HMAC calculation, the currently known issues in SHA1 are
not of concern.

### Why doesn't Aegis support biometric unlock for my device, even though it works with other apps?

The reason for this is pretty technical. In short, since you're not entering
your password when using biometric unlock, Aegis needs some other way to decrypt
the vault. For this purpose, we generate and use a key in the Android Keystore,
telling it to only allow us to use that key if the user authenticates using
their biometrics first. Some devices have buggy implementations of this feature,
resulting in the error displayed to you by Aegis in an error dialog.

If biometrics works with other apps, but not with Aegis, that means those other
apps probably perform a weaker form of biometric authentication.

### Can OTP Valid generate a strong password for me?

Yes. When setting a vault or backup password (during initial setup or in
**Settings -> Security**), tap **Generate passphrase** to generate a random
6-word Diceware passphrase. It fills both fields and reveals the words so you
can write them down.

## Backups

### How can I back up my Aegis vault to the cloud automatically?

Aegis can only automatically back up to the cloud if the app of your cloud
provider is installed on your device and fully participates in the Android
Storage Access Framework. Aegis doesn't have access to the internet and we don't
have plans to change this, so adding support for specific cloud providers in the
app is not possible.

Cloud providers currently known to be supported:
- Nextcloud

Another common setup is to configure Aegis to back up to a folder on local
storage of your device and then have a separate app (like
[Syncthing](https://syncthing.net/)) sync that folder anywhere you want.

### How do I set up cloud sync (e.g. with Nextcloud)?

In **Settings -> Backups -> Cloud sync**, turn on **Cloud sync**, confirm your
vault password (a strong password or passphrase is required), and choose between:

- **Storage provider app (SAF):** choose a target file in your cloud provider
  app (such as Nextcloud) via Android's file picker.
- **WebDAV server (direct):** enter the full HTTPS file URL (for example
  `https://cloud.example.com/remote.php/dav/files/<user>/<folder>/aegis-sync.json`),
  your username, and a password. Using an **app password** (such as a Nextcloud
  app password) is strongly recommended.

OTP Valid pushes the encrypted vault file there automatically on save; there are
no OTP Valid servers, and anyone who has the file and your backup password (if
set), otherwise your vault password, or your recovery passphrase can open the
vault.

The storage provider may retain older versions that still open with the old
password. Disabling sync, disabling encryption, and changing the sync target
do not delete the cloud file. Delete old files and version history at the
storage provider when needed.

### What are the requirements and security properties of WebDAV sync?

- **HTTPS only:** Plain `http://` URLs and HTTP redirects are rejected.
- **System certificates only:** Only certificates trusted by Android's system
  certificate store (e.g. Let's Encrypt) are accepted. Self-signed
  certificates and custom certificate pins are not supported. On Android 6
  (API 23), TLS protocol support depends on the system TLS stack.
- **Strong ETags required:** The server must provide strong ETags so OTP Valid
  can detect concurrent changes safely (`If-Match`). Servers that do not
  return strong ETags are rejected.
- **Local credential storage:** Username and password are encrypted locally
  with your vault's Master Key and are excluded from Android backups. Because
  the WebDAV URL (`pref_sync_uri`) is stored unencrypted in app preferences and
  may be included in Android cloud backups if enabled, **never enter credentials
  in the URL**. While the vault is unlocked and syncing, credentials
  temporarily reside in memory (JVM heap).
- **Switching transports:** Switching between a storage provider app (SAF) and
  a WebDAV server works as a normal sync target change.

### How do I connect a second device to my cloud sync file?

- **New device (fresh install):** On the welcome screen, tap **Restore from
  cloud file**, select the existing sync file in your cloud provider app, and
  enter the cloud vault password.
- **Device with an existing vault:** Open **Settings -> Backups -> Connect to
  existing cloud file**, select the cloud file, and enter its password. The
  local vault adopts the cloud vault (a local pre-join copy is saved first),
  both vaults are merged, your password afterwards is the cloud password, and
  you will need to re-enable biometric unlock in **Settings -> Security**.
  When joining a different vault, the old local backup password and recovery
  passphrase no longer unlock the
  joined vault. Recovery requires a recovery slot in the cloud vault.
  Matching OTP identities keep local fields under the remote UUID; differing
  fields produce conflict copies rather than discarding local entries.

The encrypted pre-join copy still opens with the old local credentials.
Export it via **Settings -> Backups -> Export pre-join copy**, choose a copy,
and select a destination in the system file picker. Disconnecting sync keeps
these copies. Panic deletes them; clearing app data or uninstalling also loses
unexported copies. They are local safety copies, not an external backup.
Joining the currently connected URI is rejected; use normal sync instead.

Note that a newly connected device has no prior sync history yet and therefore
cannot detect a provider rollback or old password slots until after its first
sync.

### How are sync conflicts and rollbacks handled?

Changes to different fields of an entry are merged automatically. If the same
field was changed on two devices since the last sync, your local version stays
and the remote version is added as a copy in the **Sync-Konflikte** group so
nothing is lost.

If the cloud provider delivers an older version (a rollback), OTP Valid does not
adopt the older data or old password slots; it rewrites the current local vault
to the cloud and shows a notice. Three consecutive rollbacks indicate an
obsolete provider cache.

### What happens if I forget my password while cloud sync is enabled?

If you set up a 12-word recovery passphrase in **Settings -> Security**, you
can unlock the vault with it, because the recovery slot is included in the
synced vault file. Without your password or recovery passphrase, the encrypted
sync file cannot be opened.

### Are the recovery codes of my accounts included in backups?

Yes. The recovery codes you store with an account in OTP Valid are part of the
encrypted vault and of every backup and JSON export. The otpauth text export
does not contain them, because they don't belong in an otpauth URI. Aegis and
older versions of OTP Valid don't know the field: they can import such a backup,
but they leave the recovery codes out, and save the vault without them. If you
move back to Aegis, copy the codes into the note of each account first.

## Encrypted Backups

### Why do I not get prompted to enter an encryption password when exporting?

Aegis uses the same password you have configured to encrypt your vault as the
password which is used when exporting and importing your vault; so when prompted, 
you will enter that when importing your vault.

## Importing

### When importing from Authenticator Plus, an error is shown claiming that Accounts.txt is missing

Make sure you supply an Authenticator Plus export file obtained through
__Settings -> Backup & Restore -> Export as Text and HTML__. The ``.db`` format
is not supported.

If it still doesn't work, please report the issue to us. As a temporary
workaround, you can try extracting the ZIP archive on a computer, recreating it
without a password and then importing that into Aegis. Another option is
extracting the ZIP archive on a computer and importing the resulting
Accounts.txt file into Aegis with the "Plain text" import option.

### Does changing my password invalidate old cloud versions and backups?

No. A password change replaces the password slot, not the master key.
Old passwords still open old cloud versions and backups.
