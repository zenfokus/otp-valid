# Hinweise für Agenten

## Nutzer sieht keine Dateien der dev-box

- Der Nutzer kann Dateisystem, Bilder (z. B. `screenshots/`) und APKs der dev-box nicht öffnen.
- Nie nur einen lokalen Pfad als Ergebnis nennen. Bilder und Artefakte im Chat zeigen
  (Bilddatei mit dem Read-Tool lesen) oder inhaltlich beschreiben.
- Ergebnisse, Befunde und Berichte stehen als Text im Chat, nicht als Verweis auf eine Datei.
- Muss der Nutzer etwas auf einem Gerät prüfen, den Weg nennen, der ohne dev-box-Zugriff geht,
  oder offen sagen, dass es nicht erreichbar ist.

## Repo

- `screenshots/` und `local.properties` nie committen.
- Tests: `JAVA_HOME=$HOME/jdks/jdk-21.0.13.1+2 ANDROID_HOME=$HOME/Android/Sdk ./gradlew -Dorg.gradle.java.home=$HOME/jdks/jdk-21.0.13.1+2 :app:testGithubDebugUnitTest :app:assembleGithubDebug`
  (Java 21 nötig, nie zwei Gradle-Läufe parallel).
