# Lock and security

Password, fingerprint, auto lock and screen security in OTP Valid.

1. Encrypt the vault with a password
2. Turn on fingerprint unlock
3. Set auto lock and screen security in the settings

OTP Valid keeps the security model of Aegis.

## Encryption

The vault is encrypted with AES-256-GCM. The key is derived from your password with scrypt. Fingerprint unlock uses the Android Keystore.

## Auto lock

Under **Settings › Security** you decide when the vault locks again, for example when you leave the app or turn off the screen.

## Screen security

Screen security blocks screenshots and hides the app in the recent apps overview. With **Tap to reveal**, codes are only shown when you tap them.
