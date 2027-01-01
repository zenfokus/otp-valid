# Etappe 4 – WebDAV-Sync, Umsetzungsplan

Stand: Etappe 4 · Re-Review M1/N5/N7/N2/N8 umgesetzt · 444 Tests, Build und Lint erfolgreich · nächster Schritt: Geräteprüfung · 2027-01-01

## Kontext

- Etappe 2–3 synchronisieren das verschlüsselte Tresor-File über SAF (`SafSyncTarget`), die Anbieter-App überträgt.
- Schwächen SAF: kein Compare-and-Swap, Anbieter-Caches liefern alte Stände (Rollback-Karten, „Anbieter liefert veraltete Datei“), Verhalten je Anbieter-App unterschiedlich, Nextcloud-App lädt verzögert hoch.
- Ziel: zweiter Transport „WebDAV direkt“ (Nextcloud, ownCloud, generische WebDAV-Server) mit echter Konflikterkennung per `ETag`/`If-Match`. Merge, Rollback-Schutz, Header-Schutz und Beitritt aus Etappe 3 bleiben unverändert und gelten für beide Transporte.

## Befunde aus dem Ist-Stand

Pfade relativ zu `app/src/main/java/com/beemdevelopment/aegis/`.

- `vault/sync/SyncTarget.java`: `read()`, `write(bytes)`, `fingerprint()`; keine Versionsmarke, kein bedingtes Schreiben.
- `VaultSyncManager` (`:19` `TargetFactory create(Uri)`, Standard `SafSyncTarget`): Zyklus lesen → `RemoteState.inspect` → Merge → `handler.apply` → erneut lesen + Hashvergleich (`:186`) → `store.stage` → `write` → Rücklesen + Hash → `store.commit`. Konfliktfenster zwischen Neu-Lesen und Schreiben ist nur durch die Wiederholung abgesichert.
- Zielidentität überall ein `Uri` (`Preferences.getSyncUri()`, `active(uri, token)`, `SyncJoin.commit/commitImport(…, Uri, …)`). `Preferences.setSyncUri()` (`:724`) gibt persistente SAF-Rechte des alten URI frei.
- Lesefehler (IOException) bleiben 24 h still (`VaultSyncManager` Ende `cycle`); `SyncPermissionException` sofort Fehler.
- `SafSyncTarget.readLimited` begrenzt auf 64 MB – wiederverwenden.
- Netzwerk: `HttpURLConnection` in `updater/UpdateClient.java`, `icons/IconPackDownloader.java`; kein OkHttp. `res/xml/network_security_config.xml` verbietet Klartext, nur System-CAs – gilt aber erst ab API 24, `minSdkVersion` ist 23.
- `crypto/KeyStoreHandle.java` erzeugt Biometrie-Schlüssel; `CryptoUtils` + `MasterKey` können beliebige Daten mit dem Masterkey verschlüsseln.
- `backup_rules.xml`: Android-Backup enthält alle SharedPreferences und `backup/aegis.json`, nicht `filesDir/sync/`.
- `Preferences.clearSyncState()` leert `filesDir/sync/` (außer `pre-join-*`), Panic löscht alles.
- Testabhängigkeiten: JUnit, Robolectric, org.json; kein HTTP-Mock.

## Entscheidungen (Empfehlung, je ein Satz Begründung)

1. **Ziel bleibt ein `Uri`**: `content://` → SAF, `https://` → WebDAV; `TargetFactory` wählt nach Schema. Begründung: Zyklus, Sessions, Beitritt und Prefs bleiben unverändert, kein paralleler Zustand.
2. **Kein Benutzername/Passwort im URI** (`userinfo` verboten, Query/Fragment verboten). Begründung: `pref_sync_uri` liegt in SharedPreferences und damit im Android-Backup.
3. **Zugangsdaten mit dem Tresor-Masterkey verschlüsselt** (AES-256-GCM über `CryptoUtils`) in `filesDir/sync/webdav-credentials.json` (AtomicFile), nie in SharedPreferences. Begründung: Sync läuft nur entsperrt, damit sind Zugangsdaten im gesperrten Zustand nicht nutzbar (stärker als ein Keystore-Schlüssel ohne Nutzerauthentisierung), `filesDir/sync/` ist nicht im Android-Backup und wird von Sync-Aus/Panic schon gelöscht.
   - Masterkey-Wechsel (Beitritt mit eigenem Tresor, `SyncJoin.commit`): Zugangsdaten im selben Schritt mit neuem Masterkey neu verschlüsseln.
   - Neues Gerät (`commitImport`): Zugangsdaten bis zum Commit nur im Speicher (`char[]`), danach verschlüsseln.
   - Fehlen sie (z. B. nach Android-Backup-Wiederherstellung): Sync pausiert, Karte „WebDAV-Anmeldung neu eingeben“.
4. **Nur HTTPS, in Code erzwungen** (Schema-Prüfung vor jeder Verbindung, zusätzlich zur Network-Security-Config), nur System-CAs, Hostname-Prüfung Standard, keine Benutzer-CAs, kein „Zertifikat trotzdem akzeptieren“. Begründung: API 23 ignoriert die Network-Security-Config, und ein Zertifikatsfehler ist hier ein Angriffsindiz.
5. **Keine Weiterleitungen** (`setInstanceFollowRedirects(false)`; 3xx = Fehler mit Zielhost im Text). Begründung: Basic-Auth-Header darf nie an einen anderen Host gehen.
6. **Authentisierung nur HTTP Basic über TLS**, Empfehlung in UI/FAQ: Nextcloud-App-Passwort. Begründung: Digest/OAuth bringen hier keinen Sicherheitsgewinn gegenüber App-Passwort + TLS, kosten aber Code.
7. **HTTP-Client `HttpURLConnection`**, keine neue Laufzeitabhängigkeit; benötigt nur GET, PUT, (optional HEAD). Kein PROPFIND/MKCOL (der Nutzer gibt einen bestehenden Ordner an). Begründung: bestehendes Muster, F-Droid-/Reproduzierbarkeit, minimale Angriffsfläche.
8. **Tests mit `okhttp3:mockwebserver` + `okhttp-tls` nur als `testImplementation`** (lokaler TLS-Server mit selbst erzeugter CA, die nur der Test über einen injizierten `SSLSocketFactory` vertraut). Begründung: echter HTTP-Weg inkl. TLS ohne echten Server; Produktionscode bekommt den Factory-Parameter nur über einen package-privaten Konstruktor.
9. **Transport-Abstraktion mit Versionsmarke**: `SyncTarget` liefert beim Lesen `Remote(bytes, tag)` und schreibt bedingt `write(bytes, expectedTag)`; Abweichung → `SyncConflictException`.
   - SAF: `tag` = SHA-256 der Bytes, bedingtes Schreiben = bisheriges Neu-Lesen + Hashvergleich (Verhalten unverändert).
   - WebDAV: `tag` = starker `ETag` der GET-Antwort; PUT mit `If-Match: <etag>`; Datei fehlt und keine Basis → PUT mit `If-None-Match: *`; schwacher (`W/`) oder fehlender ETag → Rückfall auf SAF-Verfahren (GET + Hash) und Hinweis in den Sync-Details.
   Begründung: ein Interface, Zyklus nutzt immer bedingtes Schreiben, der Rest der Logik bleibt transportneutral.
10. **Rollback-Schutz unverändert** (`rev`/`id`/`ancestors`/`slots_hash` im authentisierten Inhalt, `RemoteState`); ETag ersetzt ihn nicht. Begründung: ein Server kann eine alte Datei mit neuem ETag ausliefern.
11. **Rücklesen nach PUT bleibt** (GET, Längen- und Hashvergleich). Begründung: deckt Proxies/Server ab, die PUT bestätigen, aber anderes speichern.
12. **Auslöser wie bisher** (Entsperren, `onResume`, nach Speichern), kein WorkManager, kein Hintergrund-Sync im gesperrten Zustand.
13. **Ein Transport aktiv**, Wechsel SAF ↔ WebDAV = Zielwechsel (vorhandene Logik: Zielwechsel/Beitritt). Begründung: zwei gleichzeitige Ziele bräuchten zwei Basen und Merge-Ketten.

## Datenmodell / lokaler Zustand

- `pref_sync_uri`: `https://host/pfad/aegis-sync.json` (ohne userinfo).
- `filesDir/sync/webdav-credentials.json`: `{ "v":1, "user_hash":…, "nonce":…, "tag":…, "data": Base64(GCM(JSON{user, password})) }`, Schlüssel = Masterkey, AAD = kanonischer Ziel-URI (bindet Zugangsdaten an das Ziel).
- Kein ETag persistiert (jeder Zyklus liest neu); Basis bleibt hashbasiert (`SyncBaseStore`).
- `Preferences.setSyncUri()`: `releasePersistableUriPermission` nur für `content://`; bei Zielwechsel Zugangsdatei löschen.

## Fehler- und Offlineverhalten (WebDAV)

| Situation | Verhalten |
|---|---|
| Kein Netz, DNS, Timeout (connect 15 s, read 30 s), 5xx, 429, 423 | wie SAF-Lesefehler: dirty bleibt, nichts geschrieben, Karte erst nach 24 h ohne Erfolg |
| 401/403 | neue `SyncAuthException`: sofort Karte „Anmeldung fehlgeschlagen“, keine Wiederholung im Zyklus (Server-Sperre nach Fehlversuchen vermeiden), nächster Versuch erst nach Nutzeraktion oder nächstem Entsperren |
| TLS-Fehler (`SSLHandshakeException`, Hostname) | sofort Karte „Zertifikat ungültig“, nie Rückfall |
| 3xx | Fehler „Weiterleitung nach <host>“, nicht folgen |
| 404 beim Lesen, keine Basis (Ersteinrichtung) | wie leere Datei → anlegen mit `If-None-Match: *` |
| 404 beim Lesen, Basis vorhanden | Karte „Cloud-Datei fehlt“ mit Aktion „Neu anlegen“ (explizit, kein stilles Neuanlegen) |
| 409 (Ordner fehlt), 507 (Speicher voll) | Karte mit Klartext |
| 412 auf PUT | `SyncConflictException` → nächster Durchlauf (neu lesen, neu mergen), max. 3 wie bisher |
| Antwort > 64 MB | Fehler (`readLimited`) |
| Zugangsdatei fehlt/entschlüsselt nicht | Sync pausiert, Karte „Anmeldung neu eingeben“ |

- Fehlermeldungen in `pref_sync_last_result` nur Klasse + HTTP-Status + Host, nie Header, Passwort oder volle URL mit Pfad-Tokens.
- Unterbrochenes PUT: Nextcloud schreibt atomar (`.part`), andere evtl. nicht → vorhandene `pending`-Reparatur greift unverändert.

## UI (Einstellungen → Cloud-Sync)

- „Sync-Ziel wählen“ → Auswahl „Datei über Speicher-App“ (bisher) / „WebDAV-Server“.
- WebDAV-Dialog: Server-Datei-URL (Vorschlag: Ordner-URL + Dateiname `aegis-sync.json`), Benutzer, App-Passwort (Passwortfeld, kein Autofill-Speichern, `FLAG_SECURE`), Knopf „Verbindung testen“ (GET; zeigt: Datei vorhanden/neu, Zertifikat gültig, ETag stark/schwach).
- Danach vorhandener Ablauf: Gate (`SyncPolicy`), bei vorhandener Datei Beitritt (`SyncJoin`), sonst Erst-Upload.
- Zusammenfassung zeigt `Host · Datei`; Aktion „Anmeldung ändern“.
- Willkommensseite „Aus Cloud-Datei übernehmen“: zusätzlich WebDAV-Eingabe (Zugangsdaten bis Commit nur im Speicher).
- Strings `values/strings.xml` und `values-de-rDE/strings.xml`.

## Pakete

Je Paket eigener Branch/Worktree (`feat/webdav-w<n>`), Tests vor Commit, Sicherheitspakete erst nach Review ohne offene Befunde mergen.

### W1 Transport-Abstraktion (ohne Netzwerk)
- `SyncTarget`: `Remote read()`, `write(byte[], @Nullable String expectedTag)`; neu `SyncConflictException`, `SyncAuthException` (beide `IOException`).
- `SafSyncTarget` anpassen (Tag = Hash, bedingtes Schreiben = Neu-Lesen + Vergleich).
- `VaultSyncManager.cycle`: separates Neu-Lesen (`:186`) durch bedingtes Schreiben ersetzen; `SyncConflictException` → `continue`; `SyncAuthException` → sofort `fail`, Schleife abbrechen. `TargetFactory` nach Schema; `https` vorerst `UnsupportedOperationException`.
- `Preferences.setSyncUri`: Rechtefreigabe nur bei `content://`.
- Prüfung: alle bestehenden Tests grün; neue Fake-Target-Tests: Konflikt beim Schreiben → Neu-Merge, Auth-Fehler → kein zweiter Versuch, SAF-Verhalten unverändert.
- Profil: Codex, mit Review. Rückfall: Branch verwerfen, main unverändert.

### W2 WebDAV-Transport
- Neu `vault/sync/WebDavSyncTarget.java` (+ kleine Hilfsklasse `WebDavClient` für GET/PUT, Statusabbildung laut Tabelle), HTTPS-Pflicht, keine Redirects, Timeouts, Basic-Auth, `User-Agent` generisch (`OTP-Valid/<version>`), 64-MB-Limit, ETag-Auswertung (stark/schwach/fehlend).
- `testImplementation` `com.squareup.okhttp3:mockwebserver` + `okhttp-tls` (gleiche Version).
- Prüfung `WebDavSyncTargetTest` (lokaler TLS-Mock): GET mit ETag; PUT sendet `If-Match`; 412 → `SyncConflictException`; 404 ohne Basis → `If-None-Match: *`; 401 → `SyncAuthException`; 302 → Fehler, Authorization nicht an zweiten Host gesendet; `http://`-URI → abgelehnt ohne Verbindung; unbekanntes Zertifikat ohne Test-Trust → TLS-Fehler; schwacher ETag → Rückfall Hashvergleich; Rücklese-Abweichung → Fehler; Zugangsdaten nicht in Exception-Texten.
- Integrationstest `VaultSyncManager` + `WebDavSyncTarget` gegen Mock-Server, der einen konkurrierenden Schreiber simuliert (ETag wechselt zwischen GET und PUT) → zusammengeführt, kein Verlust.
- Profil: Codex, mit Review.

### W3 Zugangsdaten-Speicher
- Neu `vault/sync/WebDavCredentialStore.java`: speichern/laden/löschen, Masterkey-GCM, AAD = Ziel-URI, AtomicFile, `char[]` überschreiben.
- Anbindung: `TargetFactory` lädt Zugangsdaten mit Credentials aus dem Snapshot (nur entsperrt); `SyncJoin.commit` neu verschlüsseln; `commitImport` nach Commit speichern; `clearSyncState`/Zielwechsel löschen.
- `backup_rules.xml` und `backup_rules_old.xml` prüfen, dass `filesDir/sync/` ausgeschlossen bleibt.
- Prüfung `WebDavCredentialStoreTest`: Roundtrip; falscher Masterkey → Fehler; anderes Ziel (AAD) → Fehler; Datei nach `clearSyncState` weg; Join mit neuem Masterkey → lesbar mit neuem, nicht mit altem; Klartext-Passwort kommt in keiner Datei unter `filesDir` und in keiner SharedPreference vor (Byte-Suche).
- Profil: Codex, mit Review.

### W4 Oberfläche
- Zielauswahl, WebDAV-Dialog inkl. „Verbindung testen“, „Anmeldung ändern“, neue Fehlerkarten (Auth, Zertifikat, Datei fehlt + „Neu anlegen“), Willkommensseite-Beitritt per WebDAV.
- Dateien: `ui/fragments/preferences/BackupsPreferencesFragment.java`, `res/xml/preferences_backups.xml`, `ui/slides/WelcomeSlide.java`, `ui/MainActivity.java` (Karten), neues Layout `dialog_webdav.xml`, Strings de/en.
- Prüfung: Lint `:app:lintGithubDebug`; Emulator-Screenshots (Dialog, Fehlerkarten) im Chat zeigen; manueller Lauf gegen Mock nicht nötig.
- Profil: Gemini.

### W5 Doku und Datenschutz
- `PRIVACY.md`: bei WebDAV verbindet sich die App selbst mit dem vom Nutzer angegebenen Server (IP, Zeitpunkte, Dateigröße, Benutzername sichtbar für Server); Zugangsdaten nur verschlüsselt auf dem Gerät; nur HTTPS.
- `FAQ.md`: Nextcloud-Einrichtung mit App-Passwort, Datei-URL-Format, selbst signierte Zertifikate nicht unterstützt (bzw. laut Nutzerentscheidung 1), Wechsel SAF ↔ WebDAV.
- `docs/vault.md`: keine Formatänderung (bestätigen). Kommentar in `network_security_config.xml` ergänzen.
- Profil: Gemini.

### W6 Sicherheitsreview und Ende-zu-Ende
- Review W1–W3 (TLS, Redirect, Zugangsdaten, Logging, Fehlerpfade) durch Claude (Sicherheitsprüfung), Befunde vor Merge beheben.
- Ende-zu-Ende optional gegen echten Server des Nutzers (siehe Nutzerentscheidung 4).

### Reihenfolge
W1 → W2 → W3 → W4 → W5 → W6. W2 und W3 nach W1 parallel möglich (getrennte Dateien, Berührung nur in `TargetFactory`); W4 erst nach W3-Schnittstelle; W5 parallel zu W4.

## Prüfung

- Nach jedem Paket: `JAVA_HOME=$HOME/jdks/jdk-21.0.13.1+2 ANDROID_HOME=$HOME/Android/Sdk ./gradlew -Dorg.gradle.java.home=$HOME/jdks/jdk-21.0.13.1+2 :app:testGithubDebugUnitTest :app:assembleGithubDebug` (nie zwei Gradle-Läufe parallel).
- Etappenende ohne echten Server: Mock-Integrationstests (W2) + Emulator mit WebDAV-Ziel auf Mock nicht erforderlich.
- Mit echtem Server (falls gewünscht): zwei Emulatoren, Ziel Nextcloud-Datei; gleichzeitige Änderung → Merge; alte Datei per Nextcloud-Versionen zurückspielen → Rollback-Karte; App-Passwort widerrufen → Auth-Karte, kein Dauerversuch; Datei auf Server mit Upstream-Aegis importierbar.

## Risiken und Rückfall

- Server ohne starke ETags → Rückfall auf Hashvergleich (Schutz wie SAF), Hinweis anzeigen.
- Kein `If-Match`-Support trotz ETag (manche Billig-Hoster) → bedingtes PUT wird ignoriert; Rücklesen + Neu-Merge im nächsten Zyklus fängt es ab, Gabelungserkennung aus Etappe 3 verhindert Verlust.
- Fehlversuchssperre des Servers (Nextcloud Brute-Force-Schutz) → 401 ohne Wiederholung.
- Zugangsdaten an Masterkey gebunden → nach Verschlüsselung-Aus/An oder Backup-Wiederherstellung neu eingeben (gewollt).
- API 23 ohne Network-Security-Config, ältere TLS-Stacks → Code-Prüfung HTTPS; TLS < 1.2 vom System abhängig, in FAQ nennen.
- Neue Testabhängigkeit nur im Testklassenpfad; Rückfall: Mock durch eigenen `HttpServer` ersetzen.
- Rückfall gesamt: WebDAV-Ziel abwählen → SAF wie bisher; W1 ändert SAF-Verhalten nicht (Tests).

## Offene Nutzerentscheidungen

1. Selbst signierte Zertifikate: nicht unterstützt ⭐ (nur öffentliche CAs, z. B. Let's Encrypt) – alternativ Zertifikat-Pin (SHA-256) mit expliziter Bestätigung beim Einrichten (mehr Code, Pin-Wechsel bei Zertifikatserneuerung).
2. Ablage Zugangsdaten: mit Masterkey verschlüsselt, nur entsperrt nutzbar ⭐ – alternativ eigener Keystore-Schlüssel (überlebt Masterkey-Wechsel, aber im gesperrten Zustand nutzbar).
3. Neue Testabhängigkeit MockWebServer (nur Tests) ⭐ – alternativ eigener Mini-Server im Test (mehr Testcode).
4. Ende-zu-Ende gegen eigenen Nextcloud-Server: ja, mit Test-Konto und App-Passwort vom Nutzer ⭐ – nein, nur Mock.
