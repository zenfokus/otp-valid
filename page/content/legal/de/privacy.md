OTP Valid ist eine Authenticator-App. Sie ist dafür gebaut, deine Konten auf deinem
Gerät zu behalten und nirgendwo sonst.

## Was die App speichert

- Deine Konten (Schlüssel, Namen, Icons, Ordner) liegen in einem Vault auf deinem
  Gerät. Mit Passwort ist der Vault verschlüsselt und nur du kannst ihn entsperren,
  mit Passwort oder Biometrie.
- Deine Einstellungen werden auf deinem Gerät gespeichert.

## Was die App sendet

OTP Valid hat keine Analyse, keine Werbung, kein Tracking und kein Konto. Die App
sendet deinen Vault und deine Codes nie an jemanden.

Die App verbindet sich nur in zwei Fällen mit dem Internet, beide Male per HTTPS
und nur mit GitHub:

- **Icon-Pack:** wenn du antippst, um das optionale Icon-Pack
  [aegis-icons](https://github.com/aegis-icons/aegis-icons) herunterzuladen.
- **Updates** (nur die APK von GitHub; Store-Versionen haben keinen Updater): Die
  App fragt einmal, ob sie nach Updates suchen darf. Nur wenn du zustimmst, fragt
  sie GitHub höchstens einmal am Tag beim Öffnen der App nach dem neuesten
  OTP-Valid-Release. Du kannst auch in den Einstellungen oder unter „Über“ von Hand
  prüfen und die automatische Prüfung jederzeit ausschalten. Die Anfrage enthält
  nichts über dich oder deinen Vault. Eine neue Version wird erst geladen, wenn du
  auf Aktualisieren tippst, wird gegen ihre veröffentlichte Prüfsumme und den
  Signaturschlüssel von OTP Valid geprüft und erst installiert, nachdem du sie im
  Android-Installer bestätigt hast.

GitHub sieht dabei deine IP-Adresse und was angefragt wurde, wie bei jedem Download. Siehe
[Datenschutzerklärung von GitHub](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).

Links zu GitHub und Ko-fi in der App öffnen sich in deinem Browser. Die App selbst
sendet beim Antippen nichts.

## Sicherungen

- Automatische Sicherungen werden nur in einen Ordner geschrieben, den du wählst.
- Die Android-Cloud-Sicherung ist standardmäßig aus. Schaltest du sie ein, ist eine
  Kopie deines Vaults (verschlüsselt, wenn du ein Passwort nutzt) in der
  Gerätesicherung enthalten, die Google oder dein Gerätehersteller gemäß deinen
  Geräteeinstellungen speichert.
- Exporte werden nur dort gespeichert, wo du sie ablegst. Unverschlüsselte Exporte
  enthalten deine Schlüssel im Klartext; bewahre sie sicher auf.

## Berechtigungen

- Kamera: zum Scannen von QR-Codes. Bilder werden auf dem Gerät verarbeitet und nicht gespeichert.
- Internet: nur für den optionalen Icon-Pack-Download und die oben beschriebene Update-Prüfung.
- Apps installieren (nur GitHub-Version): um ein Update nach deiner Bestätigung zu installieren.
- Biometrie: zum Entsperren des Vaults, wenn du sie einschaltest.
- Benachrichtigungen und Vibration: für Sperre und Rückmeldung beim Code.

## Diese Website

Diese Website wird über GitHub Pages bereitgestellt. Sie nutzt keine Cookies, keine
Analyse und kein Tracking und lädt keine Schriften oder Skripte von fremden Servern.
Beim Aufruf einer Seite verarbeitet GitHub deine IP-Adresse und die üblichen
Anfragedaten, um die Seite auszuliefern und den Dienst abzusichern. Die Domain
otp-valid.com läuft über Cloudflare, das dieselben Anfragedaten verarbeitet, um die
Seite per HTTPS auszuliefern. Siehe
[Datenschutzerklärung von Cloudflare](https://www.cloudflare.com/de-de/privacypolicy/). Siehe
[Datenschutzerklärung von GitHub](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).

Die Live-Demo auf der Startseite läuft komplett in deinem Browser. Alle Konten und
Codes darin sind erfunden.

## Kontakt

Fragen oder Probleme: eröffne ein Issue auf
[GitHub](https://github.com/zenfokus/otp-valid/issues).

OTP Valid basiert auf [Aegis Authenticator](https://github.com/beemdevelopment/Aegis)
und steht unter der GPLv3.

*Die englische Fassung im Repository ([PRIVACY.md](https://github.com/zenfokus/otp-valid/blob/main/PRIVACY.md)) ist maßgeblich.*
