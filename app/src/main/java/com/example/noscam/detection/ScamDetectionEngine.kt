package com.example.noscam.detection

enum class IndicatorCategory(val label: String, val weight: Int) {
    URGENCY("Urgency", 1),
    AUTHORITY("Authority Impersonation", 2),
    THREATS("Threats", 3),
    FAMILY("Family Impersonation", 2),
    EMERGENCY("Emergency Narratives", 3),
    SECRECY("Secrecy", 4),
    FINANCIAL("Financial Requests", 4),
    REMOTE_ACCESS("Remote Access", 4),
    CREDENTIALS("Passwords, PINs & OTP", 5)
}

enum class RiskLevel(val label: String) {
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    HIGH("HIGH")
}

data class ScamIndicatorRule(
    val phrase: String,
    val category: IndicatorCategory
)

data class DetectedIndicator(
    val phrase: String,
    val category: IndicatorCategory,
    val weight: Int
)

data class ScamAnalysisResult(
    val riskLevel: RiskLevel,
    val score: Int,
    val detectedIndicators: List<DetectedIndicator>
)

class ScamDetectionEngine(
    private val customRules: List<ScamIndicatorRule>? = null
) {
    val rules: List<ScamIndicatorRule> = customRules ?: DEFAULT_RULES

    fun analyze(text: String): ScamAnalysisResult {
        if (text.isBlank()) {
            return ScamAnalysisResult(
                riskLevel = RiskLevel.LOW,
                score = 0,
                detectedIndicators = emptyList()
            )
        }

        val normalizedText = normalizeText(text)
        val matchedIndicators = mutableListOf<DetectedIndicator>()

        for (rule in rules) {
            val normalizedPhrase = normalizeText(rule.phrase)
            if (normalizedPhrase.isNotBlank() && normalizedText.contains(normalizedPhrase)) {
                matchedIndicators.add(
                    DetectedIndicator(
                        phrase = rule.phrase,
                        category = rule.category,
                        weight = rule.category.weight
                    )
                )
            }
        }

        val totalScore = matchedIndicators.sumOf { it.weight }
        val riskLevel = when {
            totalScore >= 7 -> RiskLevel.HIGH
            totalScore >= 3 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        return ScamAnalysisResult(
            riskLevel = riskLevel,
            score = totalScore,
            detectedIndicators = matchedIndicators
        )
    }

    private fun normalizeText(input: String): String {
        return input.lowercase()
            .replace(Regex("[^a-zàèéìòù0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        val DEFAULT_RULES = listOf(

            // Urgency (+1)
            ScamIndicatorRule("subito", IndicatorCategory.URGENCY),
            ScamIndicatorRule("urgente", IndicatorCategory.URGENCY),
            ScamIndicatorRule("urgenza", IndicatorCategory.URGENCY),
            ScamIndicatorRule("immediatamente", IndicatorCategory.URGENCY),
            ScamIndicatorRule("presto", IndicatorCategory.URGENCY),
            ScamIndicatorRule("adesso", IndicatorCategory.URGENCY),
            ScamIndicatorRule("ora", IndicatorCategory.URGENCY),
            ScamIndicatorRule("rapidamente", IndicatorCategory.URGENCY),
            ScamIndicatorRule("fretta", IndicatorCategory.URGENCY),
            ScamIndicatorRule("scadenza", IndicatorCategory.URGENCY),
            ScamIndicatorRule("oggi", IndicatorCategory.URGENCY),
            ScamIndicatorRule("minuti", IndicatorCategory.URGENCY),
            ScamIndicatorRule("emergenza", IndicatorCategory.URGENCY),
            ScamIndicatorRule("attenzione", IndicatorCategory.URGENCY),
            ScamIndicatorRule("fai presto", IndicatorCategory.URGENCY),
            ScamIndicatorRule("entro oggi", IndicatorCategory.URGENCY),
            ScamIndicatorRule("non c'è tempo", IndicatorCategory.URGENCY),
            ScamIndicatorRule("ora stesso", IndicatorCategory.URGENCY),
            ScamIndicatorRule("questione di minuti", IndicatorCategory.URGENCY),
            ScamIndicatorRule("blocco imminente", IndicatorCategory.URGENCY),

            // Authority Impersonation (+2)
            ScamIndicatorRule("banca", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("bancario", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("carabinieri", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("polizia", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("finanziere", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("guardia di finanza", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("direttore", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("direttore di banca", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("banca d'italia", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("tecnico", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("tecnico microsoft", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("operatore", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("operatore telefonico", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("procuratore", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("tribunale", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("avvocato", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("giudice", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("agente", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("ufficiale", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("poste", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("poste italiane", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("postale", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("ufficio postale", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("agenzia delle entrate", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("servizio clienti", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("ministero", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("inps", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("inail", IndicatorCategory.AUTHORITY),
            ScamIndicatorRule("comune", IndicatorCategory.AUTHORITY),

            // Threats (+3)
            ScamIndicatorRule("arresto", IndicatorCategory.THREATS),
            ScamIndicatorRule("arrestare", IndicatorCategory.THREATS),
            ScamIndicatorRule("arrestato", IndicatorCategory.THREATS),
            ScamIndicatorRule("denuncia", IndicatorCategory.THREATS),
            ScamIndicatorRule("denunciare", IndicatorCategory.THREATS),
            ScamIndicatorRule("multa", IndicatorCategory.THREATS),
            ScamIndicatorRule("sanzione", IndicatorCategory.THREATS),
            ScamIndicatorRule("penale", IndicatorCategory.THREATS),
            ScamIndicatorRule("carcere", IndicatorCategory.THREATS),
            ScamIndicatorRule("prigione", IndicatorCategory.THREATS),
            ScamIndicatorRule("blocco", IndicatorCategory.THREATS),
            ScamIndicatorRule("sospensione", IndicatorCategory.THREATS),
            ScamIndicatorRule("sequestro", IndicatorCategory.THREATS),
            ScamIndicatorRule("pignoramento", IndicatorCategory.THREATS),
            ScamIndicatorRule("pericolo", IndicatorCategory.THREATS),
            ScamIndicatorRule("incidente", IndicatorCategory.THREATS),
            ScamIndicatorRule("furto", IndicatorCategory.THREATS),
            ScamIndicatorRule("frode", IndicatorCategory.THREATS),
            ScamIndicatorRule("indagine", IndicatorCategory.THREATS),
            ScamIndicatorRule("reato", IndicatorCategory.THREATS),
            ScamIndicatorRule("mandato di cattura", IndicatorCategory.THREATS),
            ScamIndicatorRule("conseguenze legali", IndicatorCategory.THREATS),
            ScamIndicatorRule("blocco del conto", IndicatorCategory.THREATS),
            ScamIndicatorRule("sospensione del conto", IndicatorCategory.THREATS),

            // Secrecy (+4)
            ScamIndicatorRule("segreto", IndicatorCategory.SECRECY),
            ScamIndicatorRule("segreta", IndicatorCategory.SECRECY),
            ScamIndicatorRule("segretamente", IndicatorCategory.SECRECY),
            ScamIndicatorRule("confidenziale", IndicatorCategory.SECRECY),
            ScamIndicatorRule("silenzio", IndicatorCategory.SECRECY),
            ScamIndicatorRule("nascondere", IndicatorCategory.SECRECY),
            ScamIndicatorRule("tacere", IndicatorCategory.SECRECY),
            ScamIndicatorRule("riservato", IndicatorCategory.SECRECY),
            ScamIndicatorRule("discrezione", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non dire a nessuno", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non parlarne", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non chiamare", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non avvisare", IndicatorCategory.SECRECY),
            ScamIndicatorRule("mantieni il segreto", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non chiamare i tuoi familiari", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non parlarne con tua figlia", IndicatorCategory.SECRECY),
            ScamIndicatorRule("non parlarne con tuo figlio", IndicatorCategory.SECRECY),

            // Financial Requests (+4)
            ScamIndicatorRule("soldi", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("denaro", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("euro", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("contanti", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("pagamento", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("pagare", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("pagamenti", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("bonifico", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("bonifici", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("trasferimento", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("trasferire", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("versamento", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("versare", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("prelievo", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("prelevare", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("deposito", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("conto", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("iban", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("carta", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("bancomat", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("credito", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("debito", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("portafoglio", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("risparmi", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("pensione", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("stipendio", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("fattura", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("bolletta", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("ricevuta", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("commissione", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("rimborso", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("assegno", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("gioielli", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("oro", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("ricarica", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("postepay", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("buoni regalo", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("gift card", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("carta di credito", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("carta di debito", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("trasferisci il denaro", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("conto sicuro", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("versa i soldi", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("inviare denaro", IndicatorCategory.FINANCIAL),

            // Remote Access Requests (+4)
            ScamIndicatorRule("anydesk", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("teamviewer", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("software", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("applicazione", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("app", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("installare", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("installare un software", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("scaricare", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("programma", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("collegare", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("connessione", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("remoto", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("schermo", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("computer", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("dispositivo", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("telefono", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("tablet", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("cliccare", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("condividere", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("accesso", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("controllo", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("accesso remoto", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("schermo condiviso", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("installa l'applicazione", IndicatorCategory.REMOTE_ACCESS),
            ScamIndicatorRule("scarica il programma", IndicatorCategory.REMOTE_ACCESS),

            // Credentials (+5)
            ScamIndicatorRule("password", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("pin", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("otp", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codice", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codici", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("credenziali", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("sicurezza", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("verifica", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("autenticazione", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("conferma", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("sms", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("token", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("login", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("username", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("identificativo", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("sblocco", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codice otp", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("pin della carta", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codice di conferma", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codice via sms", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("codice di sicurezza", IndicatorCategory.CREDENTIALS),
            ScamIndicatorRule("chiave di accesso", IndicatorCategory.CREDENTIALS),

            // Family Impersonation (check whether FAMILY exists)
            ScamIndicatorRule("figlio", IndicatorCategory.FAMILY),
            ScamIndicatorRule("figlia", IndicatorCategory.FAMILY),
            ScamIndicatorRule("nipote", IndicatorCategory.FAMILY),
            ScamIndicatorRule("mamma", IndicatorCategory.FAMILY),
            ScamIndicatorRule("papà", IndicatorCategory.FAMILY),
            ScamIndicatorRule("madre", IndicatorCategory.FAMILY),
            ScamIndicatorRule("padre", IndicatorCategory.FAMILY),
            ScamIndicatorRule("fratello", IndicatorCategory.FAMILY),
            ScamIndicatorRule("sorella", IndicatorCategory.FAMILY),
            ScamIndicatorRule("nonno", IndicatorCategory.FAMILY),
            ScamIndicatorRule("nonna", IndicatorCategory.FAMILY),
            ScamIndicatorRule("parente", IndicatorCategory.FAMILY),
            ScamIndicatorRule("famiglia", IndicatorCategory.FAMILY),

            // Emergency Narratives (check whether EMERGENCY exists)
            ScamIndicatorRule("incidente", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("ospedale", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("ambulanza", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("ferito", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("ferita", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("perso", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("persa", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("rubato", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("rubata", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("cellulare", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("avvocato", IndicatorCategory.EMERGENCY),
            ScamIndicatorRule("emergenza", IndicatorCategory.EMERGENCY),

            // Money Collection
            ScamIndicatorRule("consegna", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("consegnare", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("ritirare", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("incaricato", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("corriere", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("pacco", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("domicilio", IndicatorCategory.FINANCIAL),
            ScamIndicatorRule("ritiro", IndicatorCategory.FINANCIAL)
        )
    }
}
