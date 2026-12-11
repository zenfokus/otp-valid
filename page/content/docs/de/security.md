---
title: Sperre und Sicherheit
nav: Sperre und Biometrie
section: safety
order: 2
description: Passwort, Fingerabdruck, automatische Sperre und Bildschirmschutz in OTP Valid.
summary: Vault mit Passwort verschlüsseln | Fingerabdruck zum Entsperren einschalten | Auto-Sperre und Bildschirmschutz in den Einstellungen festlegen
---
OTP Valid übernimmt das Sicherheitsmodell von Aegis.

## Verschlüsselung

Der Vault ist mit AES-256-GCM verschlüsselt. Der Schlüssel wird aus deinem Passwort mit scrypt abgeleitet. Für das Entsperren per Fingerabdruck nutzt die App den Android Keystore.

## Automatisches Sperren

Unter **Einstellungen › Sicherheit** legst du fest, wann der Vault wieder gesperrt wird, zum Beispiel beim Verlassen der App oder beim Ausschalten des Bildschirms.

## Bildschirmsicherheit

Die Bildschirmsicherheit verhindert Screenshots und verbirgt die App in der Übersicht der letzten Apps. Mit **Zum Aufdecken antippen** zeigt die App Codes erst, wenn du sie antippst.
