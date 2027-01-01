# Sicherheits-Re-Review WebDAV-Sync

Stand: 2026-12-30 · Branch feat/webdav-all @ 42756388 · Basis main...HEAD (app/src/main)

## Angriffsfläche und Vertrauensgrenzen
- WebDAV-Server (vom Nutzer gewählt, HTTPS): liefert Vault-Datei, ETag, Statuscodes, Location.
- Netzpfad: TLS mit Systemzertifikaten, keine Redirect-Verfolgung.
- Lokal: Zugangsdaten in `files/sync/webdav-credentials.json`, AES-GCM mit Vault-Masterkey,
  AAD = kanonisches Ziel. Status-/Fehlertexte in SharedPreferences (Teil von Android-Backup).

## Prüfung der früheren Befunde
| Nr | Befund | Status | Beleg |
|----|--------|--------|-------|
| 1 | Neubindung nur bei gleichem Origin | behoben | SyncJoin.java:191, 211-221 (Schema, Host, Port; Ziel-AAD bei save) |
| 2 | Nur starke ETags, kein unbedingter PUT | behoben | WebDavClient.java:85-98, 154; WebDavSyncTarget.java:41-45 |
| 3 | Leere 2xx nicht als „Datei fehlt“ | behoben | VaultSyncManager.java:134-136 (404 und leere 200 gleich behandelt); SyncJoinTask: tag==null → Fehler |
| 4 | 401 pausiert Sync | behoben (Einschränkung N2) | VaultSyncManager.java:93, 107, 275, 319; 403 ebenso |
| 5 | char[] → Bytes via CharsetEncoder | behoben | WebDavClient.java:25-43 (Puffer gelöscht; Header-String bleibt, bekannt) |
| 6 | kein user_hash | behoben | kein Vorkommen in app/src/main |
| 7 | 120 s Frist + 8 MB | behoben (je Anfrage, siehe N4) | WebDavClient.java:113-119, 156-168; WebDavSyncTarget.java:37 |

Zusatzprüfungen ohne Befund:
- Redirects: nicht verfolgt, 3xx → Fehler, Authorization nur an konfigurierten Host
  (WebDavClient.java:120, 140-147; Test redirectNeverContactsOtherHost).
- TLS: nur `system:`-Anker (WebDavClient.java:51-69), network_security_config ohne Cleartext,
  kein globaler HostnameVerifier/SSLSocketFactory-Override im Code.
- Credentials in Logs/Backup: keine Log-Ausgaben im Sync-Code; IO-Ursachen verworfen
  (WebDavClient.java:175-177); `files/sync` nicht in backup_rules*.xml; Statustext über Whitelist
  (Preferences.java:955-980).
- WebDavDialog: nur String-Ressourcen als Fehlertext (WebDavDialog.java:276-301), Passwort als char[],
  nach Test gelöscht, Feld bei Dismiss geleert.
- Parser: ETag-Regex, Content-Length, Location in try/catch, Größenlimit beim Streamen; Credential-
  Datei authentisch verschlüsselt, Escape-Parser prüft Länge und Hex (WebDavCredentialStore.java:90-104).
- Race setSyncUri ↔ Credential-Speicherung: auf Main-Thread direkt nacheinander
  (BackupsPreferencesFragment.java:588-591); ein dazwischen laufender Zyklus scheitert sicher mit
  SyncCredentialException, `save()` erhöht die Revision und hebt die Pause auf. Kein Leck, kein Senden
  an falsches Ziel.

## Befunde

### M1 (mittel) – Schutz vor verlorenen Updates hängt vom Server ab (Annahme)
- Fundstelle: WebDavSyncTarget.java:41-50, WebDavClient.java:129.
- Ignoriert Server oder vorgeschalteter Proxy `If-Match`/`If-None-Match: *` und antwortet 2xx, wird die
  Datei eines anderen Geräts überschrieben; die Verifikation prüft nur die eigenen Bytes. Starke ETags
  belegen keine Unterstützung bedingter Anfragen. Folge durch 3-Wege-Merge begrenzt (anderes Gerät
  merged lokal erneut), Verlust nur, wenn dieses Gerät nicht mehr synchronisiert.
- Maßnahme: im Verbindungstest bei vorhandener Datei `PUT` mit `If-None-Match: *` senden und 412
  verlangen (schreibt nichts bei konformem Server); sonst „Server nicht unterstützt“. Aufwand: klein.

### N1 (niedrig) – Join meldet Fehler, obwohl schon festgeschrieben
- Fundstelle: SyncJoin.java:248, 261; VaultManager.java:345.
- Scheitert `save()` der Zugangsdaten nach erfolgreichem Commit, wirft der Join; Vault ersetzt und
  Sync-URI gesetzt, UI zeigt Fehler. Beim Import bleibt `_repo` null, obwohl die Vault-Datei
  geschrieben ist. Kein Angreiferpfad (Speicherfehler nötig), aber inkonsistenter Zustand.
- Maßnahme: Zugangsdaten vor dem Commit speichern (an Ziel-URI und neuen Key gebunden) oder Fehler
  nach Commit nur als Warnung melden. Aufwand: klein.

### N2 (niedrig) – Auth-Pause gilt global, nicht je Ziel
- Fundstelle: VaultSyncManager.java:93, 107.
- Pausiert nach 401 und wechselt der Nutzer danach auf ein SAF-Ziel, bleibt jeder Sync stumm aus, bis
  gesperrt oder neu gestartet wird (`cancel()` setzt zurück). Verfügbarkeit, keine Vertraulichkeit.
- Maßnahme: Pause an URI koppeln oder in `Preferences.setSyncUri` `cancel()` auslösen. Aufwand: klein.

### N3 (niedrig) – Rücksprung nach fehlgeschlagenem Speichern verliert alte Zugangsdaten
- Fundstelle: BackupsPreferencesFragment.java:588-593, Preferences.java:726-728.
- `setSyncUri(uri)` löscht die Datei; `setSyncUri(oldUri)` stellt nur die URI her. Altes WebDAV-Ziel
  danach pausiert, bis Zugangsdaten neu eingegeben werden.
- Maßnahme: alte Credentials vorher laden und bei Rollback zurückschreiben. Aufwand: klein.

### N4 (niedrig) – Gesamtfrist nur je Anfrage
- Fundstelle: WebDavClient.java:113-119; VaultSyncManager.java:112.
- Zyklus aus bis zu 3 Versuchen mit GET, PUT, Verifikations-GET, Read-back-GET: langsamer Server
  blockiert den Single-Thread-Executor mehrere Minuten. Kein Datenrisiko.
- Maßnahme: Deadline je Zyklus durchreichen. Aufwand: mittel.

### N5 (niedrig, Quick Win) – Fremder Hostname aus Location im Statustext
- Fundstelle: WebDavClient.java:140-146, Preferences.java:975.
- Ein Server kann über `Location` einen beliebigen Domainnamen in den gespeicherten Sync-Status
  bringen (Köder für Social Engineering). Nur durch den gewählten Server auslösbar.
- Maßnahme: Zielhost weglassen, nur „Weiterleitung abgelehnt“. Aufwand: sehr klein.

### N6 (niedrig) – Sync-URI im Android-Backup
- Fundstelle: backup_rules.xml, backup_rules_old.xml (sharedpref enthalten).
- URI kann Server und Benutzernamen im Pfad enthalten (z. B. `/remote.php/dav/files/<user>/`) und
  geht an Cloud-Backup/Gerätetransfer. Passwort nicht betroffen.
- Maßnahme: Sync-URI in eigene, ausgeschlossene Pref-Datei oder in Doku benennen. Aufwand: klein.

### N7 (niedrig, Quick Win) – Sanitizer-Whitelist passt nicht zu Meldungen
- Fundstelle: Preferences.java:971 („64 MB“ vs. „8 MB“ in WebDavClient.java:157, 165), :973
  (404 bei PUT, IPv6-Hosts mit `:`).
- Folge: nur generisches „Sync failed“, kein Leck; Diagnose erschwert.
- Maßnahme: Texte angleichen, Testfall je Meldung. Aufwand: sehr klein.

### N8 (niedrig) – Testlücken
- Kein Test für Watchdog-Abbruch nach 120 s (Annahme: `disconnect()` aus Timer-Thread bricht die
  laufende Anfrage im Android-Stack ab) und keiner für die 401-Pause auf Manager-Ebene
  (nur `webDavMissingCredentialsPause`, `webDavWrongAadPauses`).
- Maßnahme: zwei Unit-Tests. Aufwand: klein.

Restrisiko akzeptiert: Authorization-Header als unveränderlicher String bis GC (WebDavClient.java:35-36);
kein Certificate Pinning (Systemanker genügt für Self-Hosting); Kommentar in
network_security_config.xml nennt WebDAV nicht (Doku).

## Quick Wins
1. N5 Redirect-Host aus Meldung entfernen.
2. N7 Sanitizer-Texte angleichen.
3. N2 Pause bei Zielwechsel zurücksetzen.
4. M1 Probe auf `If-None-Match: *` im Verbindungstest.

## Gesamtrisiko
Niedrig bis mittel. Alle sieben früheren Befunde sind wirksam behoben; die Fixes schaffen keine neue
Lücke für Vertraulichkeit der Zugangsdaten oder des Vaults. Offen bleiben Verfügbarkeits- und
Konsistenzthemen sowie die serverseitige Abhängigkeit bedingter PUTs (M1).

## Freigabe
Merge in main: ja. M1 und Quick Wins N5/N7/N2 als Folgepaket vor dem nächsten Release.
Umsetzung: Profil Coder (Backend, Codex); Nachprüfung M1 durch Security-Profil.

## Umsetzung am 2027-01-01

- M1 erledigt: Verbindungstest prüft vorhandene Bytes per PUT mit
  `If-None-Match: *`; nur 412 bestätigt Unterstützung. EN/DE-Fehlertext ergänzt.
- N5 erledigt: Redirect-Status enthält ausschließlich `Redirect rejected`,
  kein Ziel aus Location. Dialog verwendet weiterhin übersetzte Meldungen.
- N7 erledigt: Whitelist für 8 MB, PUT-404 und IPv6; Regressionstests ergänzt.
- N2 erledigt: Auth-Pause an Ziel-URI und Credential-Revision gebunden.
- N8 erledigt: Manager-Test für 401-Pause erweitert, Zielwechsel separat geprüft;
  HTTPS-MockWebServer-Test bestätigt Watchdog-Abbruch mit verkürzter Testfrist.
  Produktionsfrist bleibt 120 Sekunden; Android-Gerätetest weiterhin separat nötig.

Validierung: 444 Unit-Tests, keine Fehler oder übersprungenen Tests;
`:app:assembleGithubDebug` erfolgreich; `:app:lintGithubDebug` erfolgreich
(0 Fehler, 238 Warnungen, 1 Hinweis). N1/N3/N4/N6 bleiben außerhalb dieses Auftrags.
