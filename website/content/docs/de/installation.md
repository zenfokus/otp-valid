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

Stimmen beide Werte überein, ist die Datei unverändert. Der Fingerabdruck des Signaturzertifikats lautet: `[Zertifikat-SHA-256]`.

## Installieren

Tippe die APK im Download-Ordner an. Android fragt beim ersten Mal, ob dein Browser oder Dateimanager Apps installieren darf. Erlaube das nur für diesen Vorgang.

## Updates

OTP Valid sucht nicht selbst nach Updates, weil die App kein Internet braucht. Schau gelegentlich bei den Releases vorbei oder lass dich von GitHub über neue Releases benachrichtigen.
