# ComplianceGuard

![Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-green)

ComplianceGuard ist eine rein lokale Open-Source-Android-App (ohne Firebase, ohne Tracking und ohne `INTERNET`-Berechtigung) zur Durchführung, Dokumentation und Verwaltung von Audits. Die App bietet kategoriebasierte Prüflisten, eigene import-/exportierbare Vorlagen, Foto-Markierungen, lokale Berichte, Trend-Auswertungen, digitale Signaturen, AES-256-verschlüsselte ZIP-Backups und einen schreibgeschützten Abschluss mit SHA-256-Prüfsumme.

## Funktionen

- Erstellung und Verwaltung von Audits inkl. Autovervollständigung für Firma, Prüfer und Standort, Status-Filtern, Löschen und Folgeprüfungen
- Prüfkategorien für Gastronomie (HACCP), Baustellensicherheit, DSGVO/IT-Sicherheit, Immobilienprüfung und allgemeinen Betrieb
- Eigene wiederverwendbare Checklisten-Vorlagen aus bestehenden Audits speichern sowie als JSON exportieren und importieren
- Status, Schweregrad, Fristen, Notizen, direktes Sprachdiktat, Galerie-Auswahl und Kameraaufnahme für Prüfpunkte
- Foto-Markierung & Mangel-Erfassung (rote Markierungen direkt auf Beweisfotos)
- Zentrale Übersicht offener Mängel & Fristen plus optionale lokale Frist-Erinnerungen
- Dashboard-Auswertung mit Score-Verlaufsdiagramm und Filterung pro Betrieb/Standort
- Automatische Berechnung des Compliance-Scores & lokale strukturierte Berichterstellung (inkl. Bearbeitungsmodus)
- Digitale Signaturen mit gespeichertem Zeitstempel und SHA-256-Prüfsumme
- Mehrseitiger PDF-Export inkl. Kennzahlen-Leiste, Mängel-Box, eingebetteter Beweisfotos, „Seite X von Y“, nativer Android-Druck sowie CSV- und JSON-Export
- Firmen-Branding (Name, Fußzeile, Logo) für White-Label-PDF-Berichte
- Vollständiges ZIP-Backup & Wiederherstellung inkl. Beweisfotos, Branding und optionaler AES-256-GCM-Passwortverschlüsselung (plus optionalem JSON-Export)
- Zweisprachige Oberfläche (Deutsch und Englisch über Android-Sprachressourcen)
- Optionale biometrische Gerätesperre (standardmäßig deaktiviert) & Dark Mode
- 100 % lokale Persistenz mit Room (keine Cloud, kein Konto, keine Internetberechtigung)

## Technischer Stack

- Kotlin
- Jetpack Compose und Material 3
- AndroidX Navigation
- Room Database
- Coroutines und Flow
- ViewModel
- Coil (lokale Bildanzeige)
- AndroidX Biometric API

## Voraussetzungen

- Android Studio
- JDK 17 oder höher
- Android SDK mit API 37

## Einrichtung

1. Das Repository klonen.
2. Das Projekt in Android Studio öffnen.
3. Die Android-SDK-Version 37 installieren.
4. Die App über Android Studio starten oder die Debug-Version mit Gradle bauen (keine API-Keys oder Firebase-Dateien erforderlich).

Weitere Details stehen in [CONTRIBUTING.md](CONTRIBUTING.md), [docs/SETUP.md](docs/SETUP.md) sowie in der [F-Droid-Checkliste](docs/FDROID.md).

## Tests

Die lokalen Unit- und Robolectric-Tests können mit dem Gradle-Wrapper ausgeführt werden:

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
& "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" "-jar" ".\gradle\wrapper\gradle-wrapper.jar" "testDebugUnitTest"
```

## Dokumentation & Veröffentlichung

- [Lokales Setup & Release-Signierung](docs/SETUP.md)
- [F-Droid-Vorbereitung (FOSS-Build)](docs/FDROID.md)
- [Datenschutzhinweise](docs/PRIVACY.md)
- [Google Play Store Listing & Data-Safety-Checkliste](docs/PLAY_STORE_LISTING.md)
- [Monetarisierungs- & B2B-Fahrplan](docs/MONETIZATION.md)
- [Nutzungsbedingungen, Haftungsausschluss & Impressum-Vorlage](docs/TERMS_AND_DISCLAIMER.md)

## Support

Wenn das Projekt hilfreich ist, unterstützt du die Weiterentwicklung gerne über:

[![Buy Me a Coffee](https://img.buymeacoffee.com/button-api/?text=Buy%20Me%20a%20Coffee&emoji=&slug=tukori&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff)](https://buymeacoffee.com/tukori)

## Screenshots und Demo

- Screenshots können in `docs/screenshots/` sowie für F-Droid unter `fastlane/metadata/android/de-DE/images/phoneScreenshots/` abgelegt werden.
- Eine kurze Demo als GIF oder MP4 kann hier verlinkt werden.
- Empfohlenes Format: Dashboard, Prüfliste, Foto-Markup, Bericht und Signatur.
