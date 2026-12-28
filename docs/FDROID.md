# F-Droid-Checkliste (FOSS-Build)

Alle proprietären Google-/Firebase-Plugins, Play-Billing-Hinweise in der Oberfläche und Cloud-Abhängigkeiten wurden aus dem Projekt entfernt:
- Kein `google-services`-Plugin, kein `secrets`-Plugin
- Keine Firebase-, App-Check-, Play-Integrity-, Play-Billing-, Analytics- oder Werbe-Bibliotheken
- Keine `INTERNET`-Berechtigung (`AndroidManifest.xml` nutzt ausschließlich `CAMERA` für Direktfotos und `POST_NOTIFICATIONS` für optionale lokale Frist-Erinnerungen)
- Freie Lizenz: **MIT License** (`LICENSE`)
- Zweisprachige F-Droid-/Fastlane-Metadaten unter `fastlane/metadata/android/de-DE/` und `fastlane/metadata/android/en-US/`

## Letzte zwei Schritte vor der Einreichung bei F-Droid

1. **Eigene dauerhafte Paket-ID festlegen**  
   In `app/build.gradle.kts` die Platzhalter-`applicationId` (`com.aistudio.auditpro.abxyz`) in deinem GitHub-Repository durch deine eigene ID ersetzen, z. B.:
   ```kotlin
   applicationId = "io.github.tukori.complianceguard"
   ```
   *(Hinweis: Bei F-Droid sollte die `applicationId` dauerhaft und eindeutig dir gehören.)*

2. **Screenshots ergänzen & Release-Tag setzen**  
   - 2–4 aktuelle PNG-Screenshots unter `fastlane/metadata/android/de-DE/images/phoneScreenshots/` (und optional `en-US/images/phoneScreenshots/`) ablegen.
   - Auf GitHub ein Git-Tag (z. B. `v1.0.0`) erstellen.

## Beispiel-Eintrag für `fdroiddata` (`metadata/io.github.tukori.complianceguard.yml`)

```yaml
Categories:
  - Office
  - Productivity
License: MIT
SourceCode: https://github.com/TukorI/ComplianceGuard
IssueTracker: https://github.com/TukorI/ComplianceGuard/issues
AutoName: ComplianceGuard

RepoType: git
Repo: https://github.com/TukorI/ComplianceGuard.git

Builds:
  - versionName: 1.0
    versionCode: 1
    commit: v1.0.0
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0
CurrentVersionCode: 1
```
