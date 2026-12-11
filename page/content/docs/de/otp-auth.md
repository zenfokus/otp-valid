---
title: Von OTP Auth (iOS) zu OTP Valid wechseln
nav: Aus OTP Auth (iOS)
section: switch
order: 1
description: Konten samt Ordnern aus der iOS-App OTP Auth in OTP Valid auf Android übernehmen.
summary: In OTP Auth ein Backup als .otpauthdb mit Passwort erstellen | Datei aufs Android-Handy bringen | In OTP Valid unter Einstellungen › Importieren und exportieren › Aus Datei importieren OTP Auth wählen | Passwort eingeben, Vorschau prüfen, importieren
image: 05-import
---
Du exportierst deine Konten in OTP Auth als verschlüsselte Datei und importierst sie in OTP Valid. Ordner bleiben erhalten.

## Backup in OTP Auth erstellen

Erstelle in OTP Auth in den Einstellungen ein Backup und vergib ein Passwort. Du erhältst eine Datei mit der Endung `.otpauthdb`. Einzelne exportierte Konten (`.otpauth`) kann OTP Valid ebenfalls lesen.

## Datei aufs Android-Handy bringen

Übertrage die Datei auf einem Weg, dem du vertraust, zum Beispiel per Kabel über den Computer oder über deinen eigenen Cloud-Speicher.

## In OTP Valid importieren

Öffne **Einstellungen › Importieren und exportieren › Aus Datei importieren** und wähle **OTP Auth**. Nach dem Passwort siehst du eine Vorschau, gruppiert nach Ordnern.

- **Hinzufügen** behält deine bisherigen Konten.
- **Alle ersetzen** ersetzt den Vault nach einer Bestätigung.
- Einzelne Konten oder ganze Ordner kannst du vor dem Import abwählen.

Ist ein Icon-Pack installiert, bekommen die importierten Konten passende Logos, sofern es eindeutige Treffer gibt.

> Lösche die Backup-Datei nach dem Import von Computer, Cloud und aus Downloads. Sie enthält alle deine Geheimnisse.
