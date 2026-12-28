# Google Play Store Listing (Entwurf)

Alle Texte erfüllen die Google-Play-Metadatenregeln (Titel ≤ 30 Zeichen, keine Emojis, keine Großschreibung als Schreiform, keine unbelegten Werbeversprechen wie „#1“ oder „rechtssicher“).

## App-Titel (15 / 30 Zeichen)

```text
ComplianceGuard
```

## Kurzbeschreibung (71 / 80 Zeichen)

```text
Prüflisten, Fotobeweise, Signaturen und PDF-Berichte für mobile Audits.
```

## Vollständige Beschreibung

```text
ComplianceGuard unterstützt Prüfer, Hausverwaltungen, Betriebe und Dienstleister bei strukturierten Begehungen und Dokumentationen direkt und 100 % offline auf dem Smartphone.

Kernfunktionen:
• Kategorisierte Checklisten für Gastronomie (HACCP), Baustellensicherheit, DSGVO/IT-Sicherheit, Immobilienprüfung und allgemeinen Betrieb
• Eigene Prüflisten-Vorlagen speichern sowie als JSON exportieren und importieren
• Schnelle Audit-Erfassung mit Autovervollständigung für Betrieb, Prüfer und Standort
• Prüfpunkte mit Status, Schweregrad, Fristen, Notizen, Sprachdiktat, Direktkamera und Galerie-Auswahl
• Foto-Markup zur direkten roten Markierung von Mängeln auf Beweisfotos
• Zentrale Mängel- & Frist-Übersicht, optionale lokale Frist-Erinnerungen und Ein-Klick-Folgeprüfungen
• Automatischer Compliance-Score, Verlaufsdiagramm pro Standort/Betrieb und lokale strukturierte Berichtszusammenfassungen
• Digitale Unterschriften für Prüfer und Objektleitung inklusive Zeitstempel und SHA-256-Prüfsumme
• Mehrseitiger PDF-Export (inkl. Kennzahlen-Leiste, Mängel-Box, Beweisfotos und „Seite X von Y“), nativer Android-Druck sowie CSV- und JSON-Export
• Vollständiges ZIP-Backup inkl. Fotos, Firmen-Branding und optionaler AES-256-Verschlüsselung
• Firmen-Branding für PDF-Berichte mit eigenem Namen, Fußzeile und Logo
• Deutsch & Englisch, Dark Mode und optionale biometrische App-Sperre

Hinweis zur Nutzung:
ComplianceGuard ist ein rein lokales Dokumentationswerkzeug ohne Internetberechtigung, Konto oder Cloud-Übertragung und ersetzt keine Rechtsberatung oder amtliche Zertifizierung.
```

## Versionshinweise (Release Notes v1.0)

```text
Erste Veröffentlichung von ComplianceGuard: 100 % offline nutzbare Audit-App mit Checklisten, eigenen Vorlagen (JSON-Import/Export), Foto-Markup, Score-Verlauf, digitalen Signaturen, SHA-256-Prüfsumme, mehrseitigem PDF-Export, AES-256-verschlüsselten ZIP-Backups, Firmen-Branding, Deutsch/Englisch, Dark Mode und optionaler biometrischer Sperre.
```

## Checkliste für „Datensicherheit“ (Data Safety) im Play Console Formular

Vor dem Upload exakt gegen den tatsächlichen Release-Build abgleichen:

- **Keine Datenübertragung:** Die App fordert keine `INTERNET`-Berechtigung an und sendet keine Daten an Entwickler- oder Drittanbieter-Server.
- **Berechtigungen:** Zero-Permission Android Photo Picker (`PickVisualMedia`), `CAMERA` für direkte Beweisfotos und optional `POST_NOTIFICATIONS` für lokale Frist-Erinnerungen.
- **Lokale Speicherung:** Audits, Notizen, Checklisten, Vorlagen, Fotos, Signaturen und optionales Firmenlogo liegen ausschließlich lokal auf dem Gerät (`Room` / `SharedPreferences` / interner App-Speicher).
- **Konten:** Kein Benutzerkonto erforderlich.
- **Werbung / Tracking:** Keine Werbe-SDKs, keine Firebase-SDKs, keine Drittanbieter-Tracker.
- **Datenschutzerklärungs-URL:** Vor Veröffentlichung öffentlich erreichbare URL eintragen (Basis in `docs/PRIVACY.md`).
