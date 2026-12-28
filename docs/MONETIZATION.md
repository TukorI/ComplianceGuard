# Monetarisierungs- & B2B-Fahrplan (ComplianceGuard)

Dieses Dokument bündelt die geschäftliche Vorbereitung für optionale kommerzielle B2B-Angebote (z. B. White-Label-Anpassungen, individuelle Pflicht-Checklisten oder eine separate kommerzielle Play-Store-Variante). Die FOSS-Hauptversion in diesem Repository bleibt frei von Paywalls, Tracking und Google Play Billing.

## 1. Mögliche B2B- und kommerzielle Angebotsstruktur

| Modell | Preis-Richtwert | Zielgruppe | Kernumfang |
| --- | --- | --- | --- |
| **Open Source (FOSS / F-Droid)** | 0 € (MIT-Lizenz) | Einzelprüfer, Betriebe, Community | Voller lokaler Offline-Funktionsumfang inkl. Checklisten, Vorlagen, Foto-Markup, PDF-Branding und verschlüsseltem ZIP-Backup |
| **B2B-Einrichtungspaket** | 490 – 1.500 € einmalig | Hausverwaltungen, Prüfbüros, Gastronomie, Handwerk | Individuelle Pflicht-Checklisten (JSON-Vorlagen), Firmen-Branding, Geräte-Einrichtung & Einführung |
| **White-Label / Support-Vertrag** | ab 29 – 79 € / Monat (Direktvertrag) | KMU & Prüfteams | Eigene Firmen-App (eigene `applicationId`, eigenes App-Icon, Branding), regelmäßige Updates & direkter Support |

*(Optionale Tarif-Konstanten für eine separate Play-Store-Variante liegen als Referenz weiterhin in `app/src/main/java/com/example/monetization/PlanConfig.kt`, sind aber in der FOSS-App-Oberfläche deaktiviert.)*

## 2. Erste B2B-Umsätze (ohne In-App-Abo-Infrastruktur)

1. **Nische wählen:** Konzentriere dich für die ersten Kunden auf *ein* klares Anwendungsfeld (z. B. Wohnungsübergabe/Mängelprotokoll, Gastro-HACCP oder kleine Handwerks-/Baubetriebe).
2. **White-Label-Pilot (3–5 Betriebe):** Nutze die bereits integrierte Funktion **Einstellungen → Firmen-Branding (PDF-Export)** und den **JSON-Vorlagen-Import**, um Testbetrieben sofort PDF-Berichte mit eigenem Logo und eigenen Prüfpunkten zu zeigen.
3. **Preisvalidierung:** Biete Pilotkunden ein klares Einrichtungspaket für branchenspezifische Checklisten + Logo-Einrichtung + Support an.

### Kurzvorlage für Pilot-Anfragen (E-Mail / LinkedIn)

> **Betreff:** Mobile Prüf- & Mängelprotokolle offline mit eigenem Logo testen (ComplianceGuard)
>
> Hallo [Name],
>
> ich entwickle eine 100 % offline arbeitende Android-App (**ComplianceGuard**), mit der Begehungen, Beweisfotos inkl. Markierungen, digitale Unterschriften und fertige PDF-Berichte direkt vor Ort ohne Papier und ohne Cloud-Zwang erstellt werden – auf Wunsch mit Ihrem eigenen Firmenlogo im Bericht.
>
> Ich suche aktuell 3 Pilotbetriebe aus dem Bereich [Branche], die die App unverbindlich im Alltag testen und mir ehrliches Feedback geben. Im Gegenzug richte ich Ihnen kostenlos Ihre eigenen Checklisten-Vorlagen und Ihr PDF-Branding ein.
>
> Haben Sie nächste Woche 15 Minuten für eine kurze Live-Demo?
>
> Viele Grüße
> [Dein Name]

## 3. Rechtliche Pflichtpunkte vor kommerziellem Start

- Gewerbeanmeldung / steuerliche Klärung für B2B-Dienstleistungen bzw. App-Vertrieb.
- Finales Impressum, Datenschutzerklärung (`docs/PRIVACY.md`) sowie Nutzungsbedingungen/Haftungsausschluss (`docs/TERMS_AND_DISCLAIMER.md`).
- Eigene produktive `applicationId` vor Veröffentlichung im Google Play Store oder bei F-Droid festlegen.
