# Setup

## Lokale Entwicklung

1. Android Studio installieren.
2. Das Android SDK mit API 37 installieren.
3. Das Repository öffnen und Gradle synchronisieren.
4. Einen Emulator oder ein physisches Gerät auswählen.
5. Die App starten.

## Firebase

1. In der Firebase Console ein Android-App-Objekt für `com.aistudio.auditpro.abxyz` erstellen.
2. `google-services.json` als `app/google-services.json` speichern.
3. Diese Datei nicht in Git oder Releases veröffentlichen.
4. Firebase AI/Gemini und App Check aktivieren.
5. Für Debug-Builds einen Debug-App-Check-Provider verwenden.
6. Für Release-Builds Play Integrity verwenden.

Das Repository enthält keine echten Firebase- oder Gemini-Zugangsdaten.

## API-Schlüssel

Lokale Secrets werden über `.env` geladen. `.env.example` zeigt die verfügbaren Namen. `.env` und `google-services.json` werden durch `.gitignore` ausgeschlossen.

Verwende keine API-Schlüssel direkt im Kotlin-Quellcode oder in öffentlichen Commits.

## Release-Signierung

Für Android-Releases:

1. Einen eigenen Keystore außerhalb des Repository-Ordners erstellen.
2. `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` als geschützte CI-Secrets setzen.
3. Keystore-Datei und Passwörter niemals committen.
4. APK oder AAB nach jedem Upload auf dein Gerät testen.

## Backup und Datenschutz

Audits werden lokal in Room gespeichert. Cloud- und Geräteübertragungs-Backups für die Datenbank sind deaktiviert. Bei Importen und Exports ist zu prüfen, ob personenbezogene oder sensible Informationen enthalten sind.
