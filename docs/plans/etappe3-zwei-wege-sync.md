# Etappe 3 – Zwei-Wege-Sync (B4–B7), Umsetzungsplan

Entscheidungen (Nutzer, 2026-12-19): 1a alle Passwort-Slots in der Sync-Datei, 2a feldweiser Merge, Kopie nur bei gleichem Feld, 3a beide neuen Passwörter gültig plus Hinweiskarte, 4a Rollback: nichts übernehmen, lokal neu schreiben plus Hinweiskarte.

Stand: Etappe 3: B4 gebaut und getestet · 2026-12-19 · nächster Schritt: Review B4, danach B5

## Kontext

- Etappe 2 (main ff222e7e, 220 Tests) schreibt nur: `VaultSyncManager.schedulePush()` überschreibt die Sync-Datei blind mit `exportable()`-Bytes, merkt sich `pref_sync_base_hash`.
- Ziel Etappe 3: Gegenseite lesen, mit lokalem Tresor zusammenführen, zurückschreiben, weitere Geräte beitreten lassen, ohne Datenverlust und ohne dass ein Anbieter alte Zustände oder alte Passwort-Slots unterschieben kann.
- Entscheidungen 1–10 aus `docs/plans/passphrase-cloud-sync.md` gelten; Abweichungen unten als offene Fragen.

## Befunde aus dem Ist-Stand (Auswirkung auf den Plan)

- `Vault.toJson()` kennt nur `version/entries/groups/icons_optimized`; unbekannte Schlüssel gehen beim Laden/Speichern verloren → `sync`-Objekt nicht im `Vault`-Modell, sondern nur in der Sync-Datei einfügen/auslesen (VaultSyncManager).
- `VaultFile.getContent(creds)` entschlüsselt nur mit Masterkey; Header-Slots spielen dabei keine Rolle → Pull geht mit lokalem Masterkey, Header bleibt ungeprüft, bis `slots_hash` verglichen ist.
- `SlotList.exportable()` entfernt reguläre Passwort-Slots, sobald ein Backup-Slot existiert → Cloud-Datei enthält dann nur Backup- + Recovery-Slot (siehe offene Frage 1).
- Passwortwechsel = Slot entfernen + neuen Slot (neue UUID) anlegen (`SecurityPreferencesFragment.java:349-353`) → Slots lassen sich je UUID drei-Wege-abgleichen.
- `VaultEntry.toJson()` enthält keine Nutzungszähler (`usageCount`, `lastUsed`); `equivalates()` vergleicht alle synchronisierten Felder → nutzbar als Feldvergleich.
- Sync-Datei wird nur per `ACTION_CREATE_DOCUMENT` gewählt (`BackupsPreferencesFragment.java:462`) → Beitritt braucht `ACTION_OPEN_DOCUMENT`.
- Push läuft auf Single-Thread-Executor, `VaultRepository` ist nicht threadsicher → Merge-Ergebnis nur auf dem Main-Thread anwenden.
- Unit-Tests laufen mit echtem `org.json` und Robolectric → Merger rein in JVM testbar.

## Datenmodell

### Objekt `sync` im verschlüsselten Inhalt (Geschwister von `entries`)
```json
"sync": {
  "v": 1,
  "rev": 42,
  "id": "<UUID, neu je Schreibvorgang>",
  "ancestors": ["<id 41>", "<id 40>", "..."],
  "slots_hash": "<SHA-256 hex>",
  "tombstones": [{"uuid": "...", "kind": "entry|group", "h": "<SHA-256 Inhalt beim Löschen>", "at": 1734567890}]
}
```
- `v`: Formatversion; `v` > unterstützt → Sync stoppen, Karte „neuere App-Version nötig", nie schreiben.
- `rev`: neu = max(Basis-rev, Remote-rev) + 1; Anzeige und Grobprüfung bei fehlenden `ancestors`.
- `id` + `ancestors` (max. 32, neueste zuerst; bei Merge beide Eltern aufnehmen): präzise Einordnung Fast-Forward / Rollback / Gabelung.
- `slots_hash`: SHA-256 über kanonisches JSON der Header-Slots (Slots nach UUID sortiert, Schlüssel rekursiv sortiert, ohne Leerraum). Durch GCM mitauthentisiert.
- `tombstones`: Löschungen, erzeugt beim Sync aus „in Basis, lokal fehlt"; Aufbewahrung 180 Tage bzw. max. 2000, Älteste zuerst verwerfen.
- Upstream-Aegis ignoriert `sync` (unbekannter Schlüssel) → Datei bleibt importierbar.

### Lokaler Zustand
- `filesDir/sync/base-<id>.json`: exakte Bytes der zuletzt synchronisierten Datei (AtomicFile wie `VaultRepository.java:53`), Ringpuffer 3 Stände; `pref_sync_base_hash` zeigt auf den aktuellen.
- `filesDir/sync/pending.json`: Bytes des laufenden Schreibvorgangs; nach erfolgreichem Rücklesen → neue Basis.
- Neue Prefs: `pref_sync_base_id`, `pref_sync_last_success`, `pref_sync_conflicts`, `pref_sync_notice` (Rollback/Passwort anderswo geändert); alle in `clearSyncState()` mit löschen, `filesDir/sync/` ebenfalls.
- Migration aus Etappe 2: keine Basisdatei, Remote-Hash = `pref_sync_base_hash` → Remote-Bytes als Basis (rev 0) speichern; sonst „Basis unbekannt".

### Einordnung beim Pull (Remote R, Basis B)
| Fall | Erkennung | Aktion |
|---|---|---|
| Unverändert | Hash(R) = Hash(B) | nichts; lokal geändert → Push-Pfad |
| Fast-Forward | B.id ∈ R.ancestors | Drei-Wege mit B, Remote-Slots übernehmen erlaubt |
| Rollback | R.id ∈ B.ancestors | nichts übernehmen, lokalen Stand neu schreiben, Hinweiskarte |
| Gabelung | gemeinsame id in beiden ancestors, Snapshot im Ringpuffer | Drei-Wege mit diesem Snapshot, keine Remote-Slots |
| Unbekannt | sonst, oder R ohne `sync` | Drei-Wege mit leerer Basis + Tombstones, keine Remote-Slots |
| Fremder Tresor | JSON gültig, GCM-Fehler | Sync stoppen, Karte „Cloud-Datei gehört zu anderem Tresor" → B7 oder überschreiben |
| Unvollständig | JSON/Base64 ungültig | siehe Fehlerpfade |

## Merge-Regeln (VaultMerger, rein)

### Einträge (je UUID)
- Nur eine Seite geändert → übernehmen; beide gleich → einmal.
- Beide geändert → feldweiser Drei-Wege-Abgleich: `name`, `issuer`, `note`, `favorite`, `icon` (über `VaultEntryIcon.equals`/Hash), `info`, `groups`, `recovery_codes`.
  - Atomarer OTP-Block: `type` zusammen mit allen `info`-Parametern (Secret, Algorithmus, Digits, Period/Counter); nie Parameter verschiedener Fassungen kombinieren. Einzige Ausnahme: HOTP-Zähler-Maximum bei sonst identischem Block (Nutzer, 2026-12-19).
  - `groups`: Mengen-Merge (Hinzufügungen ∪, Entfernungen ∪), nie Konflikt.
  - `info` unterscheidet sich nur im HOTP-Zähler → Maximum.
  - `recovery_codes` gleiche Codes, nur `used` verschieden → ODER.
  - Gleiches Feld beidseitig verschieden → Konflikt: lokale Fassung bleibt, Remote-Fassung als Kopie (Entscheidung 7).
- Konfliktkopie: UUID namensbasiert aus (Original-UUID + Hash der Remote-Fassung) → beide Geräte erzeugen dieselbe Kopie, keine Kopien von Kopien; Gruppe „Sync-Konflikte" mit fester, abgeleiteter UUID; Gruppe wird entfernt, sobald leer.
- Gelöscht vs. geändert → Änderung behalten, Tombstone verwerfen.
- Gelöscht vs. unverändert → löschen, Tombstone anlegen (`h` = Inhaltshash).
- Leere/unbekannte Basis: Eintrag einseitig vorhanden + Tombstone der Gegenseite → löschen nur wenn Hash = `h`, sonst behalten.
- Gleiche UUID beidseitig neu (z. B. gleiche Importdatei) → feldweise mit leerer Basis.

### Gruppen
- Je UUID Drei-Wege auf `name`; beidseitig umbenannt → lokal gewinnt; gelöscht vs. umbenannt → behalten.
- Beidseitig neu mit gleichem Namen → zusammenlegen auf lokale UUID, Remote-Verweise umbiegen.
- Verweise auf gelöschte Gruppen entfernen (wie `Vault.fromJson`).

### Reihenfolge, Icons, Sonstiges
- Reihenfolge gemeinsamer UUIDs: Seite, die sie gegenüber Basis geändert hat, sonst lokal; neue Remote-Einträge in Remote-Reihenfolge anhängen.
- Icons gehören zum Eintrag (Feld `icon`); `icons_optimized` = UND.
- Ergebnis: `MergeResult` mit Vault-JSON, Konfliktanzahl, Tombstones, Flags `localChanged`/`remoteChanged`.

### Slots (SlotMerger, rein)
- Menge der Nicht-Biometrie-Passwort-Slots je UUID, Drei-Wege: Basis + Hinzufügungen beider Seiten − Entfernungen beider Seiten.
- Beidseitiger Passwortwechsel → beide neuen Slots bleiben gültig, Hinweiskarte „Passwort auf zwei Geräten geändert".
- Remote-Slot-Änderungen nur übernehmen bei Fast-Forward und passendem `slots_hash`; sonst lokale Slots.
- Ergebnis muss `SyncPolicy.checkSlots()` bestehen, sonst Remote-Slot-Änderung verwerfen + Karte.
- Lokale Biometrie-Slots bleiben (Masterkey unverändert).

## Pakete

### B4 Merge-Kern (rein, ohne Android)
- Neu `vault/sync/`: `SyncMeta.java` (Objekt `sync`, JSON-Rundlauf, Tombstone-Pruning), `SyncCanonical.java` (kanonisches JSON, `entryHash`, `slotsHash`), `VaultMerger.java`, `SlotMerger.java`, `MergeResult.java`.
- Wiederverwenden: `Vault.fromJson/toJson`, `VaultEntry.equivalates`, `UUIDMap`.
- Prüfkriterien: keine Android-Abhängigkeit; merge(x,x,x)=x; Ergebnis unabhängig von Seitenvertauschung bis auf Konfliktkopien; jede Regel oben einzeln getestet.
- Tests: `VaultMergerTest` (Fall-Tabelle Einträge/Gruppen/Reihenfolge/Tombstones/leere Basis/HOTP/Recovery-Codes/deterministische Kopie-UUID), `SlotMergerTest` (Passwortwechsel einseitig/beidseitig, Recovery ersetzt, Policy-Verstoß), `SyncMetaTest`, `SyncCanonicalTest` (Hash stabil über Parse/Serialize, Schlüsselreihenfolge egal).
- Profil: Codex, mit Review.

#### B4 Umsetzung (2026-12-19)

- Implementiert: `SyncMeta`, `SyncCanonical`, `VaultMerger`, `SlotMerger`, `MergeResult`; keine Android-Imports, Tests ohne Android-Test-Runner.
- `VaultMerger.merge(base, local, remote, now)` nimmt Vault-JSON einschließlich optionalem `sync`; `base = null` bedeutet unbekannte Basis. Ergebnis-JSON ohne `sync`, Metadaten separat im `MergeResult`. Flags vergleichen Ergebnis mit jeweiliger Seite; Konfliktanzahl zählt Einträge in der Konfliktgruppe.
- `SlotMerger.merge(base, local, remote, fastForward, authenticatedSlotsHash)` nimmt SlotLists; Ergebnis hält lokale Biometrie und liefert Hinweisstatus. Abstammungsprüfung und authentifizierten Hash liefert ab B5 der Aufrufer.
- Präzisierungen im Plansinn: Icon inklusive MIME/Hash atomar (Vergleich über Icon-Hash); Recovery-Nutzungszeitpunkt = Maximum; Basis-Tombstones wirken auch ohne `sync` im lokalen Snapshot, abgelaufene Marker wirken nicht mehr.
- Seitenvertauschung gilt für konfliktfreie Feld-/Mengen-Merges. Explizite lokale Vorrangregeln für Gruppen-UUID, parallele Gruppenumbenennung und parallele Reihenfolge bleiben richtungsabhängig; Konflikte behalten jeweils die lokale Fassung und kopieren die Remote-Fassung.
- `SyncPolicy.checkSlots()` prüft alle Passwort-Slots. Einziger geänderter Alt-Test: schwacher regulärer Slot mit starkem Backup wird nun abgelehnt, weil `exportable()` den regulären Slot nur beim Export ausblendet. Acht andere Alt-Tests unverändert, drei zusätzliche Policy-Tests.
- Prüfung: 322 Unit-Tests grün (102 neu gegenüber 220; vier neue Klassen: VaultMerger 57, SlotMerger 17, SyncMeta 15, SyncCanonical 10; SyncPolicy jetzt 12 statt 9), `assembleGithubDebug` erfolgreich. Kein Eingriff in B5/B6 oder `SlotList.exportable()`.

### B5 Pull, Basis, Rollback- und Header-Schutz
- `VaultRepository`: `exportForSync(SyncMeta, creds)` (fügt `sync` ins JSON vor Verschlüsselung), Credentials-Variante `syncable()` in `VaultFileCredentials`/`SlotList` (je nach offener Frage 1).
- Neu `vault/sync/SyncBaseStore.java` (Ringpuffer, pending, Migration Etappe 2), `vault/sync/RemoteState.java` (Klassifizierung laut Tabelle, `slots_hash`-Prüfung).
- `VaultSyncManager`: `schedulePull()` bei Entsperren (`VaultManager.loadFrom`) und `MainActivity.onResume` (entsperrt, max. alle 30 s), nur lesend; übernimmt Remote nur, wenn lokal unverändert (Fast-Forward ohne lokale Änderung).
- Push ab B5 schreibt `sync`-Objekt (rev, id, ancestors, slots_hash).
- `Preferences.java`: neue Prefs, `clearSyncState()` erweitert. `docs/vault.md`: Objekt `sync`.
- Prüfkriterien: manipulierter Header (alter Passwort-Slot bei aktuellem Inhalt) wird nie übernommen; Rollback übernimmt nichts; fremder Schlüssel stoppt ohne Schreiben.
- Tests (Fake-`SyncTarget`): unverändert, nur remote geändert, Rollback, Gabelung mit/ohne Snapshot, falscher Schlüssel, manipulierter Header, `v` zu neu, Migration mit/ohne passendem Hash, `clearSyncState` löscht Basis.
- Profil: Codex, mit Review.

### B6 Zusammenführen und Zurückschreiben
- Sync-Zyklus in `VaultSyncManager` (ersetzt blinden Push):
  1. Main: Snapshot lokales Vault-JSON + Creds + `localVersion` (Zähler in `VaultManager.save()`).
  2. Hintergrund: lesen → einordnen → `VaultMerger`/`SlotMerger`.
  3. Main: `localVersion` unverändert und entsperrt → `VaultRepository.replaceContents(...)`, ggf. `setCredentials`, `save()`, Listener → Liste neu laden; sonst Zyklus neu.
  4. Hintergrund: falls Backups an, vorher `scheduleBackup()`; Remote erneut lesen, Hash = Stand aus Schritt 2 (sonst ab 2, max. 3 Versuche) → `pending.json` → schreiben → Rücklesen → Basis + Ringpuffer.
- `VaultManager`: `saveAndBackup()` → `scheduleSync()` statt `schedulePush()`; `lock()` bricht Zyklus ab (Generation++).
- `MainActivity`: Karte „n Sync-Konflikte" (öffnet Filter auf Gruppe „Sync-Konflikte"), Hinweiskarten Rollback / Passwort anderswo geändert, analog `ErrorCardType.SYNC_ERROR` (`MainActivity.java:1763`). Einstellungen: „Jetzt synchronisieren" statt „Jetzt hochladen".
- Strings `values/` + `values-de-rDE/`.
- Prüfkriterien: kein Schreiben ohne vorherigen Lesevorgang; lokale Änderung während Zyklus geht nie verloren; Basis nur nach erfolgreichem Rücklesen.
- Tests: Wettlauf Remote ändert sich zwischen Lesen und Schreiben, lokale Änderung während Merge, 3 Fehlversuche → dirty, Sperren während Zyklus, Rollback → Neuschreiben einmal je Zyklus, abgebrochenes Schreiben + Reparatur über `pending`.
- Profil: Codex, mit Review (Karten/Strings folgen vorhandenem Muster).

### B7a Beitritt – Logik
- Neu `vault/sync/SyncJoin.java`:
  - Lokaler Masterkey entschlüsselt Remote → gleicher Tresor, normaler Sync mit unbekannter Basis.
  - Sonst Passwort → `PasswordSlotDecryptTask` auf Remote-Header-Slots → Inhalt entschlüsseln → `slots_hash` prüfen (bei Abweichung Abbruch).
  - Vorher lokaler Stand mit alten Creds nach `filesDir/sync/pre-join-<Zeit>.json`, zusätzlich `scheduleBackup()`, falls an.
  - Merge mit leerer Basis; Dubletten ohne gleiche UUID (gleiche `info` + Name + Aussteller) → lokale verwerfen; Gruppen nach Namen zusammenlegen.
  - Neue Creds = Remote-Masterkey + Remote-Passwort-Slots; lokale Slots entfallen (umschließen alten Masterkey); `KeyStoreHandle.clear()`, Biometrie aus.
  - Gate: `SyncPolicy.checkSlots()` auf Remote-Slots; Stärke wurde beim Ersteller geprüft.
  - Danach Sync-Zyklus schreiben, Basis = geschriebener Stand.
- Neues Gerät (Intro): Import aus Cloud-Datei → Basis = importierte Bytes, `pref_sync_uri` setzen.
- Tests: Join mit leerer Basis, Dublettenregel, gleicher Tresor erkannt, falsches Passwort, manipulierter Header, Biometrie-Slots entfernt, pre-join-Datei mit alten Creds lesbar.
- Profil: Codex, mit Review.

### B7b Beitritt – Oberfläche und Doku
- `BackupsPreferencesFragment` + `res/xml/preferences_backups.xml`: „Mit vorhandener Cloud-Datei verbinden" (`ACTION_OPEN_DOCUMENT`, persistente Rechte), Bestätigungsdialog „Lokaler Tresor übernimmt Cloud-Tresor; Passwort danach = Cloud-Passwort; Biometrie neu einrichten; n Einträge werden zusammengeführt".
- `ui/slides/WelcomeSlide.java`: Option „Aus Cloud-Datei übernehmen" (`ACTION_OPEN_DOCUMENT` statt Einmal-Import, Rechte dauerhaft).
- Hinweis nach Beitritt: Biometrie in Sicherheitseinstellungen neu aktivieren.
- `FAQ.md` (zweites Gerät, Konflikte, Rollback-Hinweis, neues Gerät erkennt keinen Rollback), `PRIVACY.md` (Zwei-Wege, weiterhin nur verschlüsselte Datei), `docs/vault.md`.
- Prüfung: Lint `:app:lintGithubDebug`, manuell beide Beitrittswege.
- Profil: Gemini.

### Reihenfolge
B4 → B5 → B6 → B7a → B7b, je eigener Branch, je Paket ein Chat. B7b kann nach B7a-Schnittstelle parallel zu B7a-Review laufen.

## Fehler- und Rückfallpfade

- Halbe Datei (JSON/Base64 ungültig): erneut lesen beim nächsten Auslöser (Anbieter lädt evtl. noch); `pending.json` vorhanden → eigener abgebrochener Schreibvorgang → automatisch reparieren (Merge gegen Basis, neu schreiben); sonst nach 3 Fehlversuchen Karte mit Aktion „Mit lokalem Stand überschreiben".
- Remote-Hash = `pending`-Hash: Schreiben kam an, nur Rücklesen schlug fehl → `pending` als Basis übernehmen.
- Offline/IOException beim Lesen: dirty bleibt, kein Schreiben; Fehlerkarte erst nach 24 h ohne Erfolg (`pref_sync_last_success`).
- Leere Datei (0 Bytes): wie neu → lokalen Stand schreiben. Datei gelöscht/Rechte weg: vorhandene Rechtefehler-Karte.
- Anbieter-Cache liefert alten Stand: erscheint als „unverändert" (nur Verzögerung) oder „Rollback" (lokaler Stand wird neu geschrieben); nach 3 Rollbacks in Folge Karte „Anbieter liefert veraltete Datei".
- Gabelung durch Anbieter-Konflikt (zwei Geräte schrieben offline): Merge mit gemeinsamem Snapshot oder leerer Basis + Tombstones → keine Löschung ohne Tombstone, schlimmstenfalls Konfliktkopien.
- Masterkey neu (Verschlüsselung aus/an): `clearSyncState()` wie bisher; Neuaktivierung trifft fremden Tresor → Beitritt oder bewusst überschreiben (Warnung: andere Geräte müssen neu beitreten).
- Panic-Trigger: wie Entscheidung 8, zusätzlich `filesDir/sync/` löschen.

## Risiken

- Feldweiser Merge kann semantisch Unpassendes kombinieren (z. B. neues Secret + alter Name) → Secret/Typ/Algorithmus als ein Feld `info`; Review.
- Tombstone-Ablauf (180 Tage): länger offline gewesenes Gerät kann Gelöschtes wiederbeleben (sicherer Fehler) → FAQ.
- Neues Gerät erkennt Rollback/alte Slots nicht (keine Basis) → dokumentiert; Beitritt nur mit Passwort.
- Kein atomares Compare-and-Swap bei SAF → Neu-Lesen vor Schreiben, Gabelungs-Erkennung; WebDAV (Etappe 4) als Ausweg.
- Main-Thread-Übernahme kollidiert mit offenem Bearbeiten-Dialog → lokale Version gewinnt beim Speichern, nächster Zyklus merged feldweise.
- Masterkey liegt während Zyklus im Hintergrund-Thread; Java kann ihn nicht sicher löschen → Zyklus bei Sperren abbrechen, Referenzen freigeben.
- Speicher: Ringpuffer 3 × Tresorgröße mit Icons → vertretbar, Größe prüfen.

## Prüfung Ende-zu-Ende (einmal am Etappenende)

- Unit-Tests + Build: `JAVA_HOME=$HOME/jdks/jdk-21.0.13.1+2 ANDROID_HOME=$HOME/Android/Sdk ./gradlew -Dorg.gradle.java.home=$HOME/jdks/jdk-21.0.13.1+2 :app:testGithubDebugUnitTest :app:assembleGithubDebug`
- Zwei Emulatoren, gemeinsamer Ordner (Nextcloud-App oder gemeinsamer DocumentsProvider):
  - Gerät 2 tritt mit eigenem Tresor bei, Einträge beider Seiten vorhanden, Entsperren mit Cloud-Passwort.
  - Gleichzeitige Änderung verschiedener Felder → zusammengeführt; gleiches Feld → Kopie in „Sync-Konflikte".
  - Löschen auf Gerät 1 → verschwindet auf Gerät 2; Löschen vs. Bearbeiten → bleibt.
  - Passwortwechsel auf Gerät 1 → Gerät 2 entsperrt mit neuem Passwort, Biometrie bleibt.
  - Alte Datei zurückspielen → Rollback-Hinweis, nichts übernommen, Datei neu geschrieben.
  - Header durch alten Passwort-Slot ersetzen → nicht übernommen.
  - Cloud-Datei mit Upstream-Aegis importierbar.

## Offene Fragen an den Nutzer

1. Slots der Sync-Datei: heute entfernt `exportable()` das Tresor-Passwort, sobald ein Backup-Passwort gesetzt ist; zweites Gerät müsste dann mit Backup-Passwort entsperren.
   a) Sync-Datei enthält alle Passwort-Slots (Tresor + Backup + Recovery) ⭐ – Tresor-Passwort wird offline angreifbar (bereits durch Gate Score ≥ 3 und N ≥ 2^16 abgesichert), FAQ-Text ändern.
   b) `exportable()` beibehalten – beigetretene Geräte nutzen Backup-Passwort, Tresor-Passwort bleibt gerätelokal (weicht von Entscheidung 10 ab).
2. Konflikt am selben Eintrag: feldweise zusammenführen, Kopie nur bei gleichem Feld ⭐ – oder strikt Entscheidung 7: jede beidseitige Änderung erzeugt Kopie (mehr Kopien).
3. Beidseitiger Passwortwechsel: beide neuen Passwörter gültig + Hinweiskarte ⭐ – oder Dialog „Nutzer wählt" (Planstand B5; blockiert Sync bis Auswahl).
4. Rollback erkannt: nichts übernehmen, lokalen Stand automatisch neu schreiben + Hinweiskarte ⭐ – oder Sync anhalten bis Nutzer entscheidet (Planstand B5).
