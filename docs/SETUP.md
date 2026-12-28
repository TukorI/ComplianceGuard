# Setup

## Lokale Entwicklung

1. Android Studio installieren.
2. Das Android SDK mit API 37 installieren.
3. Das Repository öffnen und Gradle synchronisieren.
4. Einen Emulator oder ein physisches Gerät auswählen.
5. Die App starten.

Das Projekt benötigt **keine Firebase-Konfiguration**, keine `google-services.json`, keine API-Schlüssel und keine `INTERNET`-Berechtigung. Alle Funktionen laufen vollständig lokal und offline.

## Release-Signierung

Für Android-Releases (Play Store oder direkte APK-Verteilung):

1. Einen eigenen Keystore außerhalb des Repository-Ordners erstellen.
2. `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` als geschützte CI-Secrets setzen.
3. Keystore-Datei und Passwörter niemals committen.
4. APK oder AAB nach jedem Build auf einem Gerät testen.

Für F-Droid-Builds übernimmt F-Droid die Signierung auf Basis des öffentlichen Quellcodes (siehe [docs/FDROID.md](FDROID.md)).

## Backup und Datenschutz

Audits werden lokal in Room gespeichert. Cloud- und Geräteübertragungs-Backups für die Datenbank sind deaktiviert (`android:allowBackup="false"`). Nutzer können vollständige ZIP-Backups inkl. Beweisfotos und Firmen-Branding lokal erstellen und auf Wunsch mit einem Passwort (AES-256-GCM) verschlüsseln. Bei Exporten ist zu prüfen, ob personenbezogene oder sensible Informationen enthalten sind.
