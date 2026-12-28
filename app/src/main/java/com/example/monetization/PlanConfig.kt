package com.example.monetization

enum class PlanTier(val id: String, val displayName: String) {
    FREE("free", "Basis (Free)"),
    PRO("pro", "Pro"),
    TEAM("team", "Business Team")
}

data class PlanEntitlements(
    val tier: PlanTier,
    val maxActiveAudits: Int?, // null = unlimited
    val aiFeaturesEnabled: Boolean,
    val customPdfBranding: Boolean,
    val teamSyncEnabled: Boolean,
    val customTemplatesEnabled: Boolean
)

data class PlanDefinition(
    val tier: PlanTier,
    val playProductIdMonthly: String?,
    val playProductIdYearly: String?,
    val priceMonthlyLabel: String,
    val priceYearlyLabel: String?,
    val targetAudience: String,
    val highlights: List<String>,
    val entitlements: PlanEntitlements
)

/**
 * Zentrale Produkt- und Tarifdefinition als Vorbereitung für Google Play Billing
 * oder B2B-Direktlizenzen. Es werden aktuell keine Zahlungen in der App verarbeitet.
 */
object PlanCatalog {
    const val PLAY_STORE_TITLE = "ComplianceGuard"
    const val MAX_PLAY_TITLE_LENGTH = 30

    val plans: List<PlanDefinition> = listOf(
        PlanDefinition(
            tier = PlanTier.FREE,
            playProductIdMonthly = null,
            playProductIdYearly = null,
            priceMonthlyLabel = "0 € / Monat",
            priceYearlyLabel = null,
            targetAudience = "Zum Testen & für Einzelbegehungen",
            highlights = listOf(
                "Bis zu 3 aktive Audits lokal auf dem Gerät",
                "Standard-Checklisten & Foto-Anhänge",
                "Digitale Signaturen & SHA-256-Prüfsumme",
                "PDF-, CSV- & JSON-Export sowie Druck"
            ),
            entitlements = PlanEntitlements(
                tier = PlanTier.FREE,
                maxActiveAudits = 3,
                aiFeaturesEnabled = false,
                customPdfBranding = false,
                teamSyncEnabled = false,
                customTemplatesEnabled = false
            )
        ),
        PlanDefinition(
            tier = PlanTier.PRO,
            playProductIdMonthly = "cg_pro_monthly",
            playProductIdYearly = "cg_pro_yearly",
            priceMonthlyLabel = "14,90 € / Monat",
            priceYearlyLabel = "149 € / Jahr (2 Monate sparen)",
            targetAudience = "Freie Prüfer, Gutachter & kleine Betriebe",
            highlights = listOf(
                "Unbegrenzte Audits & Folgeprüfungen",
                "Foto-Markierung, eigene Vorlagen & strukturierte Berichte",
                "Eigenes Firmenlogo & PDF-Kopf-/Fußzeile",
                "Vollständiges ZIP-Backup inkl. Beweisfotos"
            ),
            entitlements = PlanEntitlements(
                tier = PlanTier.PRO,
                maxActiveAudits = null,
                aiFeaturesEnabled = true,
                customPdfBranding = true,
                teamSyncEnabled = false,
                customTemplatesEnabled = true
            )
        ),
        PlanDefinition(
            tier = PlanTier.TEAM,
            playProductIdMonthly = "cg_team_seat_monthly",
            playProductIdYearly = null,
            priceMonthlyLabel = "ab 39 € / Nutzer / Monat",
            priceYearlyLabel = "Individuelle Standort- & Jahreslizenz",
            targetAudience = "Hausverwaltungen, Prüfbüros & KMU-Teams",
            highlights = listOf(
                "Alle Pro-Funktionen inklusive",
                "White-Label-Branding & eigene Pflicht-Checklisten",
                "Geplant: Cloud-Sync, Rollenrechte & Team-Dashboard",
                "Direktvertrag, Rechnung & AVV auf Anfrage"
            ),
            entitlements = PlanEntitlements(
                tier = PlanTier.TEAM,
                maxActiveAudits = null,
                aiFeaturesEnabled = true,
                customPdfBranding = true,
                teamSyncEnabled = true,
                customTemplatesEnabled = true
            )
        )
    )

    fun definitionFor(tier: PlanTier): PlanDefinition =
        plans.first { it.tier == tier }

    fun entitlementsFor(tier: PlanTier): PlanEntitlements =
        definitionFor(tier).entitlements

    fun allPlayProductIds(): List<String> = plans.flatMap { plan ->
        listOfNotNull(plan.playProductIdMonthly, plan.playProductIdYearly)
    }
}

/**
 * Austauschbare Schnittstelle für die spätere Anbindung an Google Play Billing
 * (z. B. PlayBillingEntitlementProvider).
 */
interface EntitlementProvider {
    val currentTier: PlanTier
    val isPreviewMode: Boolean
    val entitlements: PlanEntitlements
        get() = PlanCatalog.entitlementsFor(currentTier)
}

/**
 * Aktuelle Vorab-Konfiguration: schaltet lokale Funktionen und PDF-Branding
 * ohne vorgetäuschte Zahlungsabwicklung frei, solange Play Billing nicht
 * produktiv eingerichtet ist.
 */
class OpenPreviewEntitlementProvider : EntitlementProvider {
    override val currentTier: PlanTier = PlanTier.PRO
    override val isPreviewMode: Boolean = true
}
