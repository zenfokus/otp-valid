---
title: Install OTP Valid
nav: Installation
section: start
order: 1
description: How to install OTP Valid on Android and check that the APK is genuine.
summary: Download the latest APK from GitHub Releases | Compare its checksum with SHA256SUMS | Allow installs from this source and install
---
OTP Valid runs on Android 6.0 and newer. The app is published as an APK on GitHub. Every version is signed with the same key, so updates install cleanly over the previous one.

## Download the APK

Open the [releases on GitHub](https://github.com/zenfokus/otp-valid/releases) and download `otp-valid-…-release.apk` from the latest version.

## Check that it is genuine

Each release comes with a `SHA256SUMS` file. Compare the checksum of your APK with the entry there, for example on a computer:

```
sha256sum otp-valid-*.apk
```

If both values match, the file is unchanged. The signing certificate fingerprint is: `[certificate SHA-256]`.

## Install

Tap the APK in your downloads. The first time, Android asks whether your browser or file manager may install apps. Allow it for this install only.

## Updates

OTP Valid does not check for updates itself, because it does not need the internet. Check the releases now and then, or let GitHub notify you about new releases.
