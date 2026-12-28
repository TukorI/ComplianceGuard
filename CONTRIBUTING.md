# Mitwirken

Vielen Dank für dein Interesse an ComplianceGuard.

## Voraussetzungen

- Android Studio
- JDK 17 oder höher
- Android SDK API 37
- Keine API-Schlüssel oder Cloud-Konten erforderlich (100 % lokaler FOSS-Build)

## Änderungen vorbereiten

1. Einen Issue oder eine Feature-Beschreibung erstellen.
2. Einen Feature-Branch vom `main`-Branch erstellen.
3. Kleine, zusammenhängende Änderungen durchführen.
4. Unit-Tests für Fehlerfälle und neue Funktionen ergänzen.
5. `testDebugUnitTest` lokal erfolgreich ausführen.
6. Einen Pull Request mit Problem, Lösung und Testnachweis erstellen.

## Qualitätsanforderungen

- Keine echten API-Schlüssel oder Keystores committen.
- Keine personenbezogenen oder vertraulichen Audits als Testdaten verwenden.
- Bestehende Compose-, Kotlin- und Room-Muster verwenden.
- Neue Datenbankfelder immer mit einer getesteten Room-Migration bereitstellen.
- Ausgaben und Benutzerfehler verständlich behandeln.
