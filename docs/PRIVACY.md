# Datenschutz und Datenverarbeitung

## 100 % lokale Datenverarbeitung

ComplianceGuard arbeitet vollständig offline und benötigt keine `INTERNET`-Berechtigung. Alle Audits, Prüfpunkte, Notizen, Beweisfotos, Markierungen, Signaturen, Vorlagen sowie das optionale Firmen-Branding (Name, Fußzeile, Logo) werden ausschließlich lokal auf dem Gerät gespeichert (`Room`, `SharedPreferences`, interner App-Speicher). Es sind keine Firebase-, Tracking-, Analyse- oder Werbe-SDKs enthalten.

## Lokale Benachrichtigungen (optional)

Frist-Erinnerungen sind standardmäßig deaktiviert und werden bei Aktivierung rein lokal über `NotificationCompat` erzeugt, ohne Cloud-Push-Dienste.

## Manuelle Datenfreigabe

Daten verlassen das Gerät nur auf ausdrückliche Benutzeraktion:

- PDF-Bericht (inkl. Beweisfotos und optionalem Firmenlogo) und Druckauftrag
- CSV-, JSON- und Checklisten-Vorlagen-Export
- Vollständiges ZIP-Backup inkl. Beweisfotos, Firmen-Branding und optionaler AES-256-GCM-Verschlüsselung

Vor einer Freigabe sollte geprüft werden, ob die Daten personenbezogene oder vertrauliche Informationen enthalten.

## Vor dem kommerziellen Einsatz ergänzen

- Verantwortliche Stelle (Name, Anschrift, geschäftliche E-Mail-Adresse)
- Konkrete Rechtsgrundlagen (Art. 6 DSGVO), Speicherdauern und Betroffenenrechte (Auskunft, Löschung, Widerspruch)
- Öffentlich erreichbare URL für Store-Einträge (Google Play / F-Droid)

## Empfehlungen

- Keine Produktiv-Audits auf nicht verwalteten Geräten speichern.
- Geräteverschlüsselung und optionale biometrische App-Sperre verwenden.
- Backups sicher und verschlüsselt aufbewahren.
