# Datenschutz und Datenverarbeitung

## Lokale Daten

ComplianceGuard speichert Audits, Prüfpunkte, Notizen, Fotos, Signaturen und Bericht-Metadaten lokal mit Room. Die Datenbank wird nicht für Cloud- oder Geräteübertragungs-Backups freigegeben.

## Datenfreigabe

Bei Benutzeraktionen können folgende Daten geteilt werden:

- CSV-Export
- HTML-/Text-Bericht
- JSON-Export
- Vollständiges Datenbank-Backup
- KI-Bilder und Prüfungsaufforderungen

Vor einer Freigabe sollte geprüft werden, ob die Daten personenbezogene oder vertrauliche Informationen enthalten.

## Firebase und KI

Wenn Firebase-Funktionen aktiviert sind, werden Bilddaten und Aufforderungen für die KI-Verarbeitung an den konfigurierten Firebase-/Gemini-Dienst gesendet. Eine Produktionsdatenschutzerklärung muss den Anbieter, Zweck, Aufbewahrung und die Rechtsgrundlage dokumentieren.

## Empfehlungen

- Keine Produktiv-Audits auf nicht verwalteten Geräten speichern.
- Geräteverschlüsselung und Gerätesperre verwenden.
- Zugriff nur für autorisierte Personen ermöglichen.
- Backups verschlüsselt aufbewahren.
- Lösch-, Aufbewahrungs- und Exportregelungen dokumentieren.
