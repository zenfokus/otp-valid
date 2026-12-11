---
title: Switch from OTP Auth (iOS) to OTP Valid
nav: From OTP Auth (iOS)
section: switch
order: 1
description: Move your accounts and folders from the iOS app OTP Auth to OTP Valid on Android.
summary: Create a password-protected .otpauthdb backup in OTP Auth | Copy the file to your Android phone | In OTP Valid open Settings › Import & Export › Import from file and choose OTP Auth | Enter the password, check the preview, import
image: 05-import
---
You export your accounts from OTP Auth as an encrypted file and import it into OTP Valid. Folders are kept.

## Create a backup in OTP Auth

Create a backup in the OTP Auth settings and set a password. You get a file ending in `.otpauthdb`. OTP Valid can also read single exported accounts (`.otpauth`).

## Copy the file to your Android phone

Transfer the file in a way you trust, for example by cable via your computer or through your own cloud storage.

## Import in OTP Valid

Open **Settings › Import & Export › Import from file** and choose **OTP Auth**. After the password you see a preview grouped by folder.

- **Add** keeps your existing accounts.
- **Replace all** replaces the vault after a confirmation.
- You can deselect single accounts or whole folders before importing.

If an icon pack is installed, imported accounts get matching logos where the match is unambiguous.

> Delete the backup file from your computer, cloud storage and downloads after importing. It contains all your secrets.
