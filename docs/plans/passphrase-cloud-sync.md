# Passphrase und Cloud-Sync

Stand: Etappe 2/3 Sicherheitstest · 2026-12-19 · nächster Schritt: Gerätetest · Etappe 3 siehe etappe3-zwei-wege-sync.md

Feature-Notizen: `work/features/wiederherstellungs-passphrase.md`, `work/features/cloud-sync.md`.

## Kontext

Roadmap Nr. 9 (Passphrase) und Nr. 11/12 (Cloud-Sync Stufe A Upload, Stufe B Zwei-Wege). Ziel: Tresor zusätzlich per hoch-entropischer Passphrase wiederherstellbar machen und das bereits verschlüsselte Tresor-File optional mit einem Anbieter synchronisieren, ohne dass Schlüssel das Gerät verlassen.

## Bestand (Aegis-Code)

Pfade relativ zu `app/src/main/java/com/beemdevelopment/aegis/`.

| Baustein | Bestand | Ort |
|---|---|---|
| Inhaltsverschlüsselung | AES-256-GCM, Masterkey zufällig, Nonce je Verschlüsselung neu | `crypto/CryptoUtils.java`, `crypto/MasterKey.java` |
| Passwort-KDF | scrypt N=2^15, r=8, p=1, Salt 32 B; Parameter je Slot im File gespeichert | `CryptoUtils.java:32`, `ui/tasks/KeyDerivationTask.java:26`, `vault/slots/PasswordSlot.java` |
| Slots | Raw/Password/Biometric wickeln den Masterkey ein; Header = Slots + GCM-Parameter (Header selbst nicht authentisiert) | `vault/slots/Slot.java`, `SlotList.java`, `vault/VaultFile.java:135` |
| Mehrere Passwörter | Entsperren probiert alle Passwort-Slots | `ui/AuthActivity.java:172`, `ui/tasks/PasswordSlotDecryptTask.java:34` |
| Backup-Passwort | `PasswordSlot.is_backup`; `exportable()` entfernt Biometrie und, falls Backup-Slot vorhanden, reguläre Passwort-Slots | `SlotList.java:79`, `VaultFile.java:124`, `ui/fragments/preferences/SecurityPreferencesFragment.java:222,352` |
| Stärkeprüfung | zxcvbn-Anzeige beim Setzen, keine Mindestanforderung | `helpers/PasswordStrengthHelper.java`, `ui/dialogs/Dialogs.java:128` |
| Backups | SAF: Ordner (Versionen) oder Einzeldatei, persistente URI-Rechte, Hintergrund-Executor | `vault/VaultBackupManager.java`, `vault/VaultManager.java:142` (`saveAndBackup`) |
| Android-Backup | `exportable()`-Bytes | `AegisBackupAgent.java:79` |
| Tresor aus Datei übernehmen | Intro-Import übernimmt Masterkey + Slots aus Aegis-Datei | `ui/slides/WelcomeSlide.java`, `importers/AegisImporter.java:84` |
| Eintrags-IDs | UUID je Eintrag und Gruppe, keine Zeitstempel | `vault/VaultEntry.java:59`, `vault/VaultGroup.java:27` |
| Netzwerk | `INTERNET` vorhanden (Icons, Updater), `HttpURLConnection`, keine Sync-Bibliothek | `AndroidManifest.xml:7`, `updater/UpdateClient.java` |

### Was bei „Passphrase" tatsächlich fehlt

- Passphrase-Generator (Diceware) beim Setzen von Tresor- und Backup-Passwort.
- Wiederherstellungs-Passphrase als eigener Slot-Typ: heute würde ein zweiter regulärer Passwort-Slot „Passwort ändern" sperren (`SecurityPreferencesFragment.java:263`, `multiPassword`) und beim Wechsel ggf. falsch entfernt (`:323`, nimmt Index 0).
- Ablauf nach Entsperren per Wiederherstellung (neues Passwort erzwingen).
- Mindeststärke und stärkere KDF dort, wo das File offline angreifbar wird (Cloud).
- Backup mit eigener Passphrase: **vorhanden** (Backup-Passwort-Slot); nur Generator ergänzen.

### Was bei Cloud-Sync fehlt

- Stufe A (Upload) ist technisch schon über Backups in einen SAF-Ordner eines Anbieters (z. B. Nextcloud-App als DocumentsProvider) möglich; fehlt: feste Sync-Datei, Sync-Zustand, Sicherheits-Gate, Doku.
- Stufe B: Lesen der Gegenseite, Drei-Wege-Merge, Rollback-Schutz, Beitritt weiterer Geräte, Konfliktanzeige.

## Wechselwirkung A → B und Reihenfolge

1. Die Cloud-Datei enthält alle exportierbaren Passwort-Slots. Ihre Sicherheit = schwächster Slot unter Offline-Angriff. Darum Mindeststärke und KDF-Härtung (A6, B1) vor dem ersten Upload.
2. `is_recovery` (A3) ändert `SlotList.exportable()` und die Slot-Regeln. Das Dateiformat muss stehen, bevor Geräte es untereinander tauschen.
3. Slot-Abgleich zwischen Geräten (B5) muss Wiederherstellungs- und Backup-Slots kennen.
4. Masterkey bleibt bei Passwortwechsel gleich (nur Slots ändern sich); Aus-/Einschalten der Verschlüsselung erzeugt neuen Masterkey → Sync muss dann zurückgesetzt werden.

**Reihenfolge:** Etappe 1 Passphrase (A1–A6) → Etappe 2 Cloud-Kopie Push (B1–B3) → Etappe 3 Zwei-Wege-Sync (B4–B7). WebDAV direkt nur als spätere Etappe 4 (siehe Entscheidung 6).

## Leitplanken (gelten für alle Pakete)

- Nie Klartext hochladen: harte Prüfung `vaultFile.isEncrypted()` unmittelbar vor jedem Schreiben in die Sync-Datei; Sync wird beim Abschalten der Verschlüsselung deaktiviert.
- Biometrie-Slots nie in die Cloud (`exportable()` beibehalten).
- Upstream-Kompatibilität: neue Felder nur optional (`optBoolean`/`optJSONObject`), Aegis kann Dateien weiter öffnen.
- Keine Passphrase in Zwischenablage, Logs, Audit-Log; Anzeige-Screens mit `FLAG_SECURE`; `char[]` nach Gebrauch überschreiben.
- Sicherheitspakete (Profil „mit Review") erst committen, wenn Review ohne offene Befunde.
- Unit-Tests: `./gradlew :app:testGithubDebugUnitTest --tests '<Klasse>'`; Build: `./gradlew :app:assembleGithubDebug`.

## Etappe 1 – Passphrase

### A1 Passphrase-Generator (Kern)
- Neu: `crypto/PassphraseGenerator.java`, `app/src/main/res/raw/eff_large_wordlist.txt` (7776 Wörter, Lizenzhinweis in `LicensesActivity`-Quelle bzw. `README`).
- `generate(int words)` mit `SecureRandom`, Index per `nextInt(7776)` (keine Modulo-Verzerrung), Trenner `-`; `entropyBits(words)`.
- Liste beim Laden prüfen: genau 7776 eindeutige Einträge, sonst Exception.
- Prüfung: Unit-Test `PassphraseGeneratorTest` (Wortanzahl, Wörter aus Liste, keine Wiederholung über 1000 Läufe identisch, Entropie 12 Wörter ≈ 155 bit, defekte Liste wirft).
- Profil: Codex, mit Review.

### A2 Generator im Passwort-Dialog
- `ui/dialogs/Dialogs.java:128` (`showSetPasswordDialog`), `res/layout/dialog_password.xml`, `ui/slides/SecuritySetupSlide.java`: Knopf „Passphrase erzeugen" (6 Wörter für Tresor-/Backup-Passwort), füllt beide Felder, schaltet Sichtbarkeit an, Hinweis „notieren".
- zxcvbn-Anzeige bleibt (`PasswordStrengthHelper`).
- Prüfung: manuell Intro + Einstellungen (Tresor- und Backup-Passwort), Entsperren mit erzeugter Passphrase.
- Profil: Gemini (UI).

### A3 Slot-Flag `is_recovery`
- `vault/slots/PasswordSlot.java`: Feld `_isRecovery`, JSON `is_recovery`; `Slot.java:143` per `optBoolean("is_recovery", false)`.
- `SlotList.java`: `findRecoverySlots()`; `findRegularPasswordSlots()` und `findBackupPasswordSlots()` schließen Recovery aus; `exportable()` behält Recovery-Slots immer (Entscheidung 3).
- `docs/vault.md`: Feld dokumentieren.
- Prüfung: `SlotTest`/`VaultTest` erweitern: JSON-Rundlauf, Datei ohne Feld = regulär, `exportable()` mit/ohne Backup-Slot, Entsperren per Recovery-Slot über `PasswordSlotDecryptTask.decrypt`.
- Profil: Codex, mit Review.

### A4 Wiederherstellungs-Passphrase einrichten
- `SecurityPreferencesFragment.java` + `res/xml/preferences_security.xml`: Eintrag „Wiederherstellungs-Passphrase" (erstellen/ersetzen/entfernen), nur bei aktiver Verschlüsselung.
- Ablauf: 12 Wörter erzeugen → einmal anzeigen (FLAG_SECURE, nummeriert, kein Kopieren) → Bestätigung durch Eingabe von 3 zufälligen Wortpositionen → `KeyDerivationTask` → Slot mit `is_recovery=true`, vorhandenen Recovery-Slot ersetzen → `saveAndBackup()`.
- `SetPasswordListener` (`:312`) auf `findRegularPasswordSlots()` ohne Recovery umstellen (aus A3 automatisch), `multiPassword`-Sperre prüfen.
- Prüfung: manuell einrichten, ersetzen, entfernen; Passwortwechsel lässt Recovery-Slot unberührt (Unit-Test auf SlotList-Ebene).
- Profil: Codex, mit Review.

### A5 Entsperren per Wiederherstellung
- `ui/AuthActivity.java` (`PasswordDerivationListener`, `:343`): ist `result.getSlot()` Recovery-Slot → nach Entsperren Pflichtdialog „Neues Passwort setzen" (`showSetPasswordDialog`), Hinweis, Recovery-Passphrase danach zu erneuern; Audit-Log-Ereignis (ohne Geheimnis).
- Biometrie-Entsperren unverändert.
- Prüfung: manuell Passwort „vergessen" → Recovery → neues Passwort → Neustart, Entsperren mit neuem Passwort.
- Profil: Codex, mit Review.

### A6 KDF-Härtung neuer Slots
- `CryptoUtils.java:32`: neue Konstante für neue Slots (Entscheidung 4: N=2^16), alte Slots lesen weiter ihre gespeicherten Parameter. Optional Hinweis „Passwort neu setzen, um Schutz zu erhöhen" bei Slots mit N<2^16.
- Risiko: Speicher (64 MiB) und Dauer auf Geräten mit minSdk 23; Messung vorab.
- Prüfung: `SCryptTest` + neuer Test „Slot mit N=2^15 entsperrt weiter"; Messung Entsperrdauer auf ältestem verfügbaren Gerät/Emulator (Ziel < 2 s).
- Profil: Codex, mit Review.

## Etappe 2 – Cloud-Kopie (Stufe A, nur Upload)

Transport: Storage Access Framework (Einzeldatei über `ACTION_CREATE_DOCUMENT`/`ACTION_OPEN_DOCUMENT`, persistente Rechte). Die Anbieter-App (Nextcloud, Drive, Syncthing-Ordner, …) überträgt; die App selbst baut keine Verbindung auf.

### B1 Sync-Gate
- Neu: `vault/sync/SyncPolicy.java`. Aktivieren nur wenn: Verschlüsselung an; Passwort einmal neu eingeben (Bestätigung über `PasswordSlotDecryptTask`), zxcvbn-Score ≥ 3 oder Generator-Passphrase; Backup-Passwort analog, falls gesetzt; Slots mit N<2^16 → Aufforderung zum Neusetzen.
- Prüfung: Unit-Tests der Regeln (Score, N, unverschlüsselt → abgelehnt).
- Profil: Codex, mit Review.

### B2 Push in Sync-Datei
- Neu: `vault/sync/SyncTarget.java` (Interface: `read() → bytes`, `write(bytes)`, `fingerprint()`), `vault/sync/SafSyncTarget.java` (Schreiben analog `VaultBackupManager.createBackup(File, Uri)`, Modus `"wt"`, danach Rücklesen + SHA-256-Vergleich), `vault/sync/VaultSyncManager.java` (Executor, Zustand).
- `Preferences.java`: `pref_sync_uri`, `pref_sync_base_hash`, `pref_sync_dirty`, `pref_sync_last_result`.
- `VaultManager.saveAndBackup()` (`:142`): nach `save()` → `syncManager.schedulePush()` mit `exportable()`-Bytes; `disableEncryption()` (`:121`) → Sync aus.
- Fehler als Karte analog Backup-Fehlerkarte (`ui/MainActivity.java:1747`).
- Prüfung: Unit-Tests `VaultSyncManager` mit Fake-`SyncTarget` (kein Upload bei unverschlüsselt, Fehlerpfad, Rücklese-Abweichung = Fehler); manuell mit Nextcloud-App als Ziel.
- Profil: Codex, mit Review.

### B3 Einstellungen, Doku, Datenschutz
- `res/xml/preferences_backups.xml` (oder eigene Seite „Cloud-Sync"), Strings in `res/values/strings.xml`.
- `PRIVACY.md`: Abschnitt „Cloud-Sync (optional)": nur das verschlüsselte Tresor-File geht an den vom Nutzer gewählten Anbieter, über dessen App; Klartext-Passwörter und unverschlüsselte Schlüssel werden nicht hochgeladen; verschlüsselte Schlüssel-Slots sind enthalten; Anbieter sieht Dateigröße, Zeitpunkte, IP (über die Anbieter-App); Sicherheit hängt an Passwort/Passphrase. Abschnitt „Permissions" unverändert.
- `FAQ.md`: Einrichtung mit Nextcloud, Verhalten bei Passwortverlust (Recovery-Passphrase).
- Prüfung: Durchsicht; Lint `./gradlew :app:lintGithubDebug`.
- Profil: Gemini.

## Etappe 3 – Zwei-Wege-Sync (Stufe B)

### B4 Drei-Wege-Merge (rein, ohne Android)
- Neu: `vault/sync/VaultMerger.java`: Eingabe Basis-, lokaler, entfernter `Vault`-JSON; Abgleich je UUID (Einträge, Gruppen).
- Regeln: nur eine Seite geändert → übernehmen; beide gleich geändert → einmal; beide verschieden geändert → lokal behalten, entfernte Fassung als Kopie mit neuer UUID und Kennzeichen (Entscheidung 7); gelöscht vs. geändert → Änderung behalten; Gruppenverweise auf gelöschte Gruppen entfernen; Reihenfolge der Seite, die sie geändert hat, sonst lokal + neue entfernte angehängt; `icons_optimized` = UND.
- Ergebnis meldet Konfliktanzahl.
- Prüfung: `VaultMergerTest` mit Tabelle aller Fälle, Idempotenz (merge(x,x,x)=x), Kommutativität bis auf Konfliktkopien.
- Profil: Codex, mit Review.

### B5 Pull, Basis-Snapshot, Rollback- und Header-Schutz
- Basis: `filesDir/aegis-sync-base.json` = zuletzt synchronisierter Stand als verschlüsseltes `VaultFile` (AtomicFile wie `VaultRepository.java:53`).
- Im verschlüsselten Inhalt neues optionales Objekt `sync`: `rev` (monoton), `slots_hash` (SHA-256 der kanonischen exportierbaren Slot-Liste). Wird durch GCM mit authentisiert; Aegis ignoriert es.
- Pull bei Entsperren und `onResume` (nur entsperrt): Bytes lesen → Hash = Basis? fertig. Sonst mit Masterkey im Speicher entschlüsseln; GCM-Fehler → „anderer Schlüssel", Sync stoppen. `rev` < Basis-`rev` → Rollback, ablehnen + Karte. `slots_hash` ≠ Header → Header verwerfen (manipuliert).
- Slot-Abgleich: lokale Zugangsdaten = entfernte Nicht-Biometrie-Slots + lokale Biometrie-Slots, nur wenn entfernt geändert und `slots_hash` passt; beide Seiten Slots geändert → Nutzer wählt.
- `docs/vault.md`: Objekt `sync` dokumentieren.
- Prüfung: Unit-Tests mit Fake-Target: unverändert, nur entfernt geändert, Rollback, falscher Schlüssel, manipulierter Header (alter Passwort-Slot), Slot-Konflikt.
- Profil: Codex, mit Review.

### B6 Zusammenführen und Zurückschreiben
- `VaultSyncManager`: entfernt und lokal geändert → `VaultMerger` → lokal speichern → vor dem Schreiben Gegenseite erneut lesen, Hash muss dem gemergten Stand entsprechen (sonst neu mergen, max. 3 Versuche) → schreiben, Rücklesen, Basis + `rev+1` setzen.
- Konfliktkarte in `MainActivity` mit Anzahl; Kopien über Suche/Kennzeichen auffindbar.
- Vor jedem Überschreiben lokalen Stand zusätzlich per vorhandenem Backup sichern (`scheduleBackup`), falls Backups an.
- Prüfung: Unit-Tests Wettlauf (Gegenseite ändert sich zwischen Lesen und Schreiben), manuell zwei Emulatoren auf gemeinsamen Ordner.
- Profil: Codex, mit Review.

### B7 Beitritt weiterer Geräte
- Neues Gerät: `WelcomeSlide` „Aus Cloud-Datei übernehmen" = vorhandener Import + danach Sync mit derselben URI aktivieren (Basis = importierter Stand).
- Bestehendes Gerät mit eigenem Tresor: „Mit Cloud-Datei verbinden" → Passwort der Cloud-Datei → entfernten Masterkey übernehmen, lokale Einträge per Merge (leere Basis) einmischen, lokale Biometrie neu einrichten (Entscheidung 9).
- Prüfung: manuell beide Wege mit zwei Emulatoren; Unit-Test Merge mit leerer Basis.
- Profil: Codex, mit Review.

## Etappe 4 (optional, später) – WebDAV direkt
- `WebDavSyncTarget` hinter `SyncTarget`, `ETag`/`If-Match` für echte Konflikterkennung, nur HTTPS, Zugangsdaten per Android Keystore verschlüsselt. Erst angehen, wenn SAF-Anbieter in Etappe 3 unzuverlässig sind (veraltete Caches). Eigener Plan, `PRIVACY.md` erneut anpassen.
- Umsetzungsplan: `docs/plans/etappe4-webdav.md` (Zugangsdaten dort mit Masterkey statt Keystore verschlüsselt, siehe Entscheidung 3).

## Risiken

- Offline-Angriff auf Cloud-Datei → B1-Gate, A6, Recovery 12 Wörter.
- Datenverlust durch Rollback/Replay des Anbieters → `rev` + Basis (B5). Neues Gerät kann Rollback nicht erkennen (dokumentieren).
- Wiedereinspielen alter Passwort-Slots → `slots_hash` im authentisierten Inhalt (B5).
- SAF ohne atomares Compare-and-Swap, Anbieter-Caches → Rücklesen + Neu-Merge; WebDAV als Ausweg.
- Unterbrochenes Schreiben (`"wt"`) → Rücklese-Prüfung, Fehlerkarte, nächster Push repariert; Basis erst nach erfolgreicher Prüfung setzen.
- Speicher/Dauer scrypt N=2^16 auf Altgeräten → Messung in A6.
- Paralleler Agent im selben Verzeichnis: Pakete auf eigenem Branch/Worktree umsetzen.

## Prüfung Ende-zu-Ende (einmal je Etappenende)

- Etappe 1: Recovery einrichten → Passwort vergessen → Entsperren per Recovery → neues Passwort; Backup-Datei mit Recovery in `docs/decrypt.py` öffnen.
- Etappe 2: Sync-Ziel Nextcloud-Ordner, Eintrag anlegen, Datei auf Server ist verschlüsselt (`header.slots` gesetzt, `db` Base64), keine Biometrie-Slots; mit Upstream-Aegis importierbar.
- Etappe 3: zwei Emulatoren, gleichzeitige Änderungen, Konfliktkopie erscheint; alte Datei zurückspielen → Rollback-Karte.

## Offene Entscheidungen (mit Empfehlung)

1. Wortliste: EFF large (Englisch, 7776 Wörter, CC-BY 3.0) ⭐ – deutsche Diceware-Liste nur mit geprüfter Lizenz.
2. Länge Wiederherstellungs-Passphrase: 12 Wörter (≈155 bit, laut Feature-Notiz) ⭐ – 8 Wörter (≈103 bit) wären kürzer, reichen kryptografisch.
3. Recovery-Slot auch in Backups und Cloud-Datei: ja ⭐ – sonst hilft Recovery nicht beim Gerätewechsel.
4. scrypt N für neue Slots: 2^16 nach Messung ⭐ – 2^15 belassen (schwächer offline) oder 2^17 (128 MiB, OOM-Risiko).
5. Mindeststärke: Pflicht nur bei aktivem Sync (zxcvbn ≥ 3) ⭐, sonst nur Anzeige wie bisher.
6. Transport: nur SAF in Etappe 2–3 ⭐ – WebDAV direkt erst bei nachgewiesenen Anbieterproblemen (Etappe 4).
7. Konflikt am selben Eintrag: beide behalten, entfernte als gekennzeichnete Kopie ⭐ – Dialog je Konflikt.
8. Panic-Trigger: nur lokal löschen und Sync abschalten ⭐ – Cloud-Datei bleibt (bewusst als Rettung).
9. Beitritt mit eigenem Tresor: entfernten Masterkey übernehmen, lokale Einträge einmischen ⭐.
10. Passwort-Slots zwischen Geräten synchronisieren (gemeinsame Zugangsdaten) ⭐ – gerätelokale Passwörter machen die Cloud-Datei für neue Geräte unklar.

### Sicherheitsreview Etappe 2 – Nachprüfung

- Dauerhaftes Gate vor Export und Schreiben; Passwortdialoge erzwingen Score 3.
- Rücklesen mit Länge und Hash; Schreibfehler erhalten genau einen Sofort-Retry.
- Dirty-Retry beim Laden/Entsperren; Generation schützt neuere Aufträge.
- URI-Prüfung vor jedem Schreibversuch; alte persistente Rechte freigeben.
- Rechtefehler beim Aktivieren: Fehlerdialog, Sync aus.
- Aktivierungspasswörter nach Entschlüsselung auch bei Fehler überschreiben.
- FAQ, Datenschutz und Aktivierungsdialog nennen Backup-Passwort und Altdateien.
- Unit-Tests: KDF-/Slot-Gate, Retry, Generation, Zielwechsel.
- Gerätetest offen: SAF-Provider, Rechteentzug, Dialogabbruch, Start-Retry.
- Kein Rollout; kein Merge. UI-/Providerfälle ohne neue Unit-Tests.

#### Alltag nach Passwort- oder Zielwechsel

Die Sync-Datei mit Backup-Passwort öffnen, falls gesetzt, sonst mit
Tresor-Passwort, alternativ mit Wiederherstellungs-Passphrase.
Nach Passwortwechsel alte Dateiversionen beim Speicheranbieter prüfen und
gegebenenfalls löschen. Sync-Aus, Verschlüsselung-Aus und Zielwechsel
entfernen weder alte Cloud-Dateien noch deren Versionshistorie.

#### Geänderte Dateien im Sicherheitsfix

- Java: Preferences, Dialogs, BackupsPreferencesFragment, VaultManager.
- Sync: SafSyncTarget, SyncPolicy, VaultSyncManager.
- Tests: VaultSyncManagerTest (fünf zusätzliche Regressionstests).
- Texte: values/strings.xml und values-de-rDE/strings.xml.
- Dokumentation: FAQ.md, PRIVACY.md, dieser Plan.

Abweichung: Passwort-Gate zentral in Dialogs statt doppelt in
SecurityPreferencesFragment; gilt für beide Passwortdialoge.
Rücklese-Hashprüfung war bereits vorhanden; Länge und Retry ergänzt.
Screenshots und local.properties bleiben außerhalb des Commits.

Validierung 2026-12-19: 220 Unit-Tests, keine Fehler; GithubDebug-APK
erfolgreich gebaut. Gradle-Läufe sequenziell; erster Start am
schreibgeschützten Cache blockiert, anschließend mit Cache-Zugriff.
Letzter Lauf prüft sämtliche Codeänderungen. Kein Gerätetest.
