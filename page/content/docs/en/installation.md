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

If both values match, the file is unchanged. The signing certificate fingerprint is: `fe:74:53:50:14:75:aa:15:8a:a2:07:c4:ba:91:97:90:a5:2f:25:8e:9a:55:d2:7e:ad:86:d0:5b:3f:83:61:67`.

## Install

Tap the APK in your downloads. The first time, Android asks whether your browser or file manager may install apps. Allow it for this install only.

## Updates

The GitHub version of OTP Valid can check for updates itself. On first start it asks whether it may; if you agree, it looks for a new release at most once a day when you open the app. You can also check by hand in the settings or on the About page. An update is only downloaded when you tap Update, is checked against its checksum and the OTP Valid signing key, and is installed after you confirm it in the Android installer. Without the automatic check, look at the releases now and then or let GitHub notify you about new releases.
