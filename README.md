# ComplianceGuard

![Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-green)

ComplianceGuard ist eine Android-App zur Durchführung, Dokumentation und Verwaltung von Audits. Die App bietet kategoriebasierte Prüflisten, KI-gestützte Sichtprüfungen, Berichte, Signaturen und einen revisionssicheren Abschluss.

## Funktionen

- Erstellung und Verwaltung von Audits
- Prüfkategorien für Gastronomie, Baustelle, Datenschutz, IT-Sicherheit und allgemeine Prozesse
- Status, Schweregrad, Fristen, Notizen und Fotos für Prüfpunkte
- Automatische Berechnung des Compliance-Scores
- KI-gestützte Sichtprüfung und Berichtserstellung
- Digitale Signaturen mit gespeichertem Zeitstempel und Bericht-Hash
- CSV-, HTML- und JSON-Export
- Vollständiger JSON-Backup- und Import-Workflow
- Biometrische Gerätesperre
- Lokale Persistenz mit Room

## Technischer Stack

- Kotlin
- Jetpack Compose und Material 3
- AndroidX Navigation
- Room Database
- Coroutines und Flow
- ViewModel
- Firebase App Check
- Firebase AI
- Retrofit und Moshi
- Biometric API

## Voraussetzungen

- Android Studio
- JDK 17 oder höher
- Android SDK mit API 37
- Optional: `google-services.json` für Firebase-Funktionen

## Einrichtung

1. Das Repository klonen.
2. Das Projekt in Android Studio öffnen.
3. Die Android-SDK-Version 37 installieren.
4. Optional eine gültige `app/google-services.json` hinterlegen.
5. Die App über Android Studio starten oder die Debug-Version mit Gradle bauen.

Weitere Details stehen in [CONTRIBUTING.md](CONTRIBUTING.md), einschließlich Firebase-, App-Check- und Keystore-Hinweisen.

## Tests

Die lokalen Unit- und Robolectric-Tests können mit dem Gradle-Wrapper ausgeführt werden:

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
& "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" "-jar" ".\gradle\wrapper\gradle-wrapper.jar" "testDebugUnitTest"
```

## Support

Wenn das Projekt hilfreich ist, unterstützt du die Weiterentwicklung gerne über:

[![Buy Me a Coffee](https://img.buymeacoffee.com/button-api/?text=Buy%20Me%20a%20Coffee&emoji=&slug=tukori&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff)](https://buymeacoffee.com/tukori)

## Screenshots und Demo

- Screenshots können in `docs/screenshots/` abgelegt werden.
- Eine kurze Demo als GIF oder MP4 kann hier verlinkt werden.
- Empfohlenes Format: Dashboard, Prüfliste, KI-Analyse, Bericht und Signatur.
