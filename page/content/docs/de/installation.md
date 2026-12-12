---
title: OTP Valid installieren
nav: Installation
section: start
order: 1
description: So installierst du OTP Valid auf Android und prüfst, dass die APK echt ist.
summary: Neueste APK von den GitHub-Releases laden | Prüfsumme mit SHA256SUMS vergleichen | Installation aus dieser Quelle erlauben und installieren
---
OTP Valid läuft auf Android 6.0 und neuer. Die App gibt es als APK auf GitHub. Jede Version ist mit demselben Schlüssel signiert, damit Updates sich sauber über die alte Version installieren.

## APK herunterladen

Öffne die [Releases auf GitHub](https://github.com/zenfokus/otp-valid/releases) und lade bei der neuesten Version die Datei `otp-valid-…-release.apk` herunter.

## Echtheit prüfen

Zu jedem Release gibt es die Datei `SHA256SUMS`. Vergleiche die Prüfsumme deiner APK mit dem Eintrag dort, zum Beispiel am Computer:

```
sha256sum otp-valid-*.apk
```

Stimmen beide Werte überein, ist die Datei unverändert. Der Fingerabdruck des Signaturzertifikats lautet: `fe:74:53:50:14:75:aa:15:8a:a2:07:c4:ba:91:97:90:a5:2f:25:8e:9a:55:d2:7e:ad:86:d0:5b:3f:83:61:67`.

## Installieren

Tippe die APK im Download-Ordner an. Android fragt beim ersten Mal, ob dein Browser oder Dateimanager Apps installieren darf. Erlaube das nur für diesen Vorgang.

## Updates

Die GitHub-Version von OTP Valid kann selbst nach Updates suchen. Beim ersten Start fragt sie, ob sie das darf; stimmst du zu, schaut sie höchstens einmal am Tag beim Öffnen nach einem neuen Release. Von Hand geht das auch in den Einstellungen oder unter „Über“. Ein Update wird erst geladen, wenn du auf Aktualisieren tippst, gegen Prüfsumme und Signaturschlüssel von OTP Valid geprüft und erst nach deiner Bestätigung im Android-Installer installiert. Ohne automatische Prüfung schau gelegentlich bei den Releases vorbei oder lass dich von GitHub benachrichtigen.
