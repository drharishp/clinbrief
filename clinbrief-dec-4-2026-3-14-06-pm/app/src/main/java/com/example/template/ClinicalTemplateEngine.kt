package com.example.template

import java.util.Locale

enum class ClinicalTemplatePreset(
    val label: String,
    val description: String
) {
    PSYCHIATRIC_ASSESSMENT(
        label = "Psychiatric Eval",
        description = "Structures History, MSE domains, DSM/ICD Diagnosis & Rx"
    ),
    GENERAL_CLINICAL(
        label = "General Clinical",
        description = "Balanced 4-section outpatient consultation format"
    ),
    FOLLOW_UP_REVIEW(
        label = "Follow-Up Note",
        description = "Focused interval history, current MSE, diagnosis & Rx"
    )
}

data class ParsedClinicalTemplate(
    val clinicalHistory: String,
    val mse: String,
    val diagnosis: String,
    val prescription: String,
    val detectedSections: List<String>
)

object ClinicalTemplateEngine {

    private enum class TargetSection(val title: String) {
        CLINICAL_HISTORY("Clinical History"),
        MSE("MSE"),
        DIAGNOSIS("Diagnosis"),
        PRESCRIPTION("Prescription")
    }

    private data class MarkerPattern(
        val section: TargetSection,
        val regex: Regex
    )

    // Matches explicit headings either at start of line or spoken inline (e.g. "Clinical history: ..." or "MSE ...")
    private val markerPatterns = listOf(
        MarkerPattern(
            TargetSection.CLINICAL_HISTORY,
            Regex(
                """(?:^|(?<=[\n\r.!?]\s)|(?<=[\n\r]))\s*(?:clinical\s+history|history\s+of\s+present\s+illness|present\s+illness|presenting\s+complaint|chief\s+complaint|hpi|patient\s+history|background\s+history)\s*(?::|-|\s+(?=[a-zA-Z0-9]))""",
                RegexOption.IGNORE_CASE
            )
        ),
        MarkerPattern(
            TargetSection.MSE,
            Regex(
                """(?:^|(?<=[\n\r.!?]\s)|(?<=[\n\r]))\s*(?:mental\s+status\s+examination|mental\s+status\s+exam|mental\s+state\s+exam|mse|clinical\s+observations|examination\s+findings|on\s+examination)\s*(?::|-|\s+(?=[a-zA-Z0-9]))""",
                RegexOption.IGNORE_CASE
            )
        ),
        MarkerPattern(
            TargetSection.DIAGNOSIS,
            Regex(
                """(?:^|(?<=[\n\r.!?]\s)|(?<=[\n\r]))\s*(?:provisional\s+diagnosis|working\s+diagnosis|differential\s+diagnosis|diagnostic\s+impression|diagnosis|assessment\s+impression|icd\s*-?\s*10|dsm\s*-?\s*5)\s*(?::|-|\s+(?=[a-zA-Z0-9]))""",
                RegexOption.IGNORE_CASE
            )
        ),
        MarkerPattern(
            TargetSection.PRESCRIPTION,
            Regex(
                """(?:^|(?<=[\n\r.!?]\s)|(?<=[\n\r]))\s*(?:prescription|prescriptions|medications|medication\s+plan|treatment\s+plan|recommendations|rx|plan)\s*(?::|-|\s+(?=[a-zA-Z0-9]))""",
                RegexOption.IGNORE_CASE
            )
        )
    )

    private val historyKeywords = listOf(
        "history", "presents with", "presented with", "complains of", "complaining of",
        "reports", "reported", "experiencing", "onset", "duration", "past medical",
        "past psychiatric", "family history", "social history", "allergies", "allergic",
        "sleep disturbance", "insomnia", "poor appetite", "weight loss", "weight gain",
        "fatigue", "stressor", "trauma", "alcohol", "smoking", "tobacco", "substance",
        "prior trial", "previously took", "years ago", "months ago", "weeks ago", "since last",
        "referred for", "referred by"
    )

    private val mseKeywords = listOf(
        "appearance", "well-groomed", "well groomed", "kempt", "disheveled", "eye contact",
        "cooperative", "guarded", "psychomotor", "agitated", "agitation", "retardation",
        "speech", "pressured", "slurred", "coherent", "normal rate", "tone", "volume",
        "mood", "affect", "euthymic", "dysthymic", "anxious", "irritable", "constricted",
        "blunted", "flat", "labile", "congruent", "thought process", "linear", "goal-directed",
        "tangential", "circumstantial", "flight of ideas", "loose associations", "thought content",
        "suicidal", "homicidal", "self-harm", "self harm", "denies si", "denies hi",
        "hallucination", "delusion", "paranoia", "perceptual", "oriented", "orientation",
        "alert", "cognition", "memory", "concentration", "attention", "insight", "judgment"
    )

    private val diagnosisKeywords = listOf(
        "diagnosis", "diagnosed", "diagnose", "impression", "formulation", "meets criteria",
        "consistent with", "suggestive of", "differential", "rule out", "provisional",
        "major depressive", "depression", "generalized anxiety", "anxiety disorder",
        "bipolar", "adhd", "attention deficit", "ptsd", "post-traumatic", "ocd",
        "obsessive", "panic disorder", "schizophrenia", "psychosis", "insomnia disorder",
        "adjustment disorder", "substance use", "hypertension", "diabetes", "hypothyroidism",
        "migraine", "disorder", "syndrome", "episode", "icd", "dsm"
    )

    private val prescriptionKeywords = listOf(
        "prescribe", "prescribed", "prescription", "rx", "tablet", "tab ", "capsule", "cap ",
        "mg", "mcg", "ml", "dose", "dosage", "once daily", "twice daily", "three times",
        "at bedtime", "in the morning", "after food", "before food", "od", "bd", "bid", "tid",
        "qid", "hs", "prn", "po ", "start ", "initiate ", "continue ", "increase ", "taper ",
        "discontinue ", "refill", "for 2 weeks", "for 4 weeks", "for 1 month", "days",
        "follow-up", "follow up", "psychotherapy", "cbt", "counseling", "lab work", "blood test",
        "sertraline", "escitalopram", "fluoxetine", "paroxetine", "citalopram", "venlafaxine",
        "duloxetine", "bupropion", "mirtazapine", "trazodone", "quetiapine", "risperidone",
        "olanzapine", "aripiprazole", "clonazepam", "lorazepam", "alprazolam", "zolpidem",
        "lithium", "lamotrigine", "valproate", "methylphenidate", "atomoxetine", "propranolol",
        "hydroxyzine", "gabapentin", "pregabalin", "melatonin", "amoxicillin", "ibuprofen",
        "acetaminophen", "paracetamol", "metformin", "atorvastatin", "omeprazole"
    )

    private val icd10Regex = Regex("""\b[A-TV-Z]\d{2}(?:\.\d{1,2})?\b""")
    private val doseRegex = Regex("""\b\d+(?:\.\d+)?\s*(?:mg|mcg|g|ml|iu|units?)\b""", RegexOption.IGNORE_CASE)
    private val medSuffixRegex = Regex(
        """\b[a-z]{4,}(?:pam|lam|pine|pram|oxetine|zole|statin|mycin|cillin|olol|pril|sartan|done|phen|tidine|prazole)\b""",
        RegexOption.IGNORE_CASE
    )

    fun parseTranscript(
        rawTranscript: String,
        preset: ClinicalTemplatePreset = ClinicalTemplatePreset.PSYCHIATRIC_ASSESSMENT
    ): ParsedClinicalTemplate {
        val normalized = normalizeSpokenInput(rawTranscript)
        if (normalized.isBlank()) {
            return ParsedClinicalTemplate(
                clinicalHistory = "",
                mse = "",
                diagnosis = "",
                prescription = "",
                detectedSections = emptyList()
            )
        }

        val buckets = linkedMapOf(
            TargetSection.CLINICAL_HISTORY to mutableListOf<String>(),
            TargetSection.MSE to mutableListOf<String>(),
            TargetSection.DIAGNOSIS to mutableListOf<String>(),
            TargetSection.PRESCRIPTION to mutableListOf<String>()
        )

        // 1. Find explicit section headings / spoken cue markers in transcript order
        val matches = markerPatterns.flatMap { pattern ->
            pattern.regex.findAll(normalized).map { match ->
                Triple(match.range.first, match.range.last + 1, pattern.section)
            }
        }.sortedBy { it.first }

        // Deduplicate overlapping markers
        val nonOverlapping = mutableListOf<Triple<Int, Int, TargetSection>>()
        for (m in matches) {
            val prev = nonOverlapping.lastOrNull()
            if (prev == null || m.first >= prev.second) {
                nonOverlapping.add(m)
            }
        }

        if (nonOverlapping.isNotEmpty()) {
            // Any leading text before the first marker goes to heuristic sentence classification
            val leadingText = normalized.substring(0, nonOverlapping.first().first).trim()
            if (leadingText.isNotBlank()) {
                classifyUnlabeledChunk(leadingText, buckets)
            }

            for (i in nonOverlapping.indices) {
                val startContent = nonOverlapping[i].second
                val endContent = if (i + 1 < nonOverlapping.size) {
                    nonOverlapping[i + 1].first
                } else {
                    normalized.length
                }
                val chunk = normalized.substring(startContent, endContent)
                    .trim()
                    .trimStart(':', '-', ' ')
                    .trim()
                if (chunk.isNotBlank()) {
                    buckets[nonOverlapping[i].third]?.add(chunk)
                }
            }
        } else {
            // 2. Pure unstructured speech-to-text input: classify sentence by sentence
            classifyUnlabeledChunk(normalized, buckets)
        }

        val historyText = formatHistory(buckets[TargetSection.CLINICAL_HISTORY].orEmpty(), preset)
        val mseText = formatMse(buckets[TargetSection.MSE].orEmpty(), preset)
        val diagnosisText = formatDiagnosis(buckets[TargetSection.DIAGNOSIS].orEmpty())
        val rxText = formatPrescription(buckets[TargetSection.PRESCRIPTION].orEmpty(), preset)

        val detected = buildList {
            if (historyText.isNotBlank()) add(TargetSection.CLINICAL_HISTORY.title)
            if (mseText.isNotBlank()) add(TargetSection.MSE.title)
            if (diagnosisText.isNotBlank()) add(TargetSection.DIAGNOSIS.title)
            if (rxText.isNotBlank()) add(TargetSection.PRESCRIPTION.title)
        }

        return ParsedClinicalTemplate(
            clinicalHistory = historyText,
            mse = mseText,
            diagnosis = diagnosisText,
            prescription = rxText,
            detectedSections = detected
        )
    }

    private fun normalizeSpokenInput(input: String): String {
        return input
            .replace("\r\n", "\n")
            .replace(Regex("""\b(?:new line|next line|newline)\b""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""\s+\bcomma\b""", RegexOption.IGNORE_CASE), ",")
            .replace(Regex("""\s+\bperiod\b""", RegexOption.IGNORE_CASE), ".")
            .replace(Regex("""\s+\bcolon\b""", RegexOption.IGNORE_CASE), ":")
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun classifyUnlabeledChunk(
        text: String,
        buckets: Map<TargetSection, MutableList<String>>
    ) {
        val segments = splitIntoClinicalStatements(text)
        var lastSection = TargetSection.CLINICAL_HISTORY
        for (statement in segments) {
            val classified = scoreStatement(statement, fallback = lastSection)
            buckets[classified]?.add(statement)
            lastSection = classified
        }
    }

    private fun splitIntoClinicalStatements(text: String): List<String> {
        val lines = text.split("\n")
        val statements = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("""(?<=[.!?])\s+(?=[A-Z0-9])|;\s+"""))
            for (part in parts) {
                val clean = part.trim()
                if (clean.isNotEmpty()) statements.add(clean)
            }
        }
        return statements
    }

    private fun scoreStatement(statement: String, fallback: TargetSection): TargetSection {
        val lower = statement.lowercase(Locale.US)
        var historyScore = 0
        var mseScore = 0
        var dxScore = 0
        var rxScore = 0

        historyKeywords.forEach { kw -> if (lower.contains(kw)) historyScore += 2 }
        mseKeywords.forEach { kw -> if (lower.contains(kw)) mseScore += 2 }
        diagnosisKeywords.forEach { kw -> if (lower.contains(kw)) dxScore += 2 }
        prescriptionKeywords.forEach { kw -> if (lower.contains(kw)) rxScore += 2 }

        if (icd10Regex.containsMatchIn(statement)) dxScore += 4
        if (doseRegex.containsMatchIn(statement)) rxScore += 4
        if (medSuffixRegex.containsMatchIn(statement)) rxScore += 3

        // Phrases like "no prior psychiatric history" belong in history, not MSE
        if (lower.contains("history of") || lower.contains("reports ") || lower.contains("complains of")) {
            historyScore += 2
        }
        // Phrases like "denies suicidal ideation" belong in MSE
        if (lower.contains("suicidal") || lower.contains("homicidal") || lower.contains("oriented")) {
            mseScore += 3
        }

        val best = maxOf(historyScore, mseScore, dxScore, rxScore)
        if (best == 0) return fallback

        return when (best) {
            rxScore -> TargetSection.PRESCRIPTION
            dxScore -> TargetSection.DIAGNOSIS
            mseScore -> TargetSection.MSE
            else -> TargetSection.CLINICAL_HISTORY
        }
    }

    private fun formatHistory(chunks: List<String>, preset: ClinicalTemplatePreset): String {
        val joined = chunks.joinToString("\n") { it.trim() }.trim()
        if (joined.isBlank()) return ""
        return when (preset) {
            ClinicalTemplatePreset.FOLLOW_UP_REVIEW -> "Interval History:\n$joined"
            else -> joined
        }
    }

    private fun formatMse(chunks: List<String>, preset: ClinicalTemplatePreset): String {
        val joined = chunks.joinToString("\n") { it.trim() }.trim()
        if (joined.isBlank()) return ""
        if (preset != ClinicalTemplatePreset.PSYCHIATRIC_ASSESSMENT) return joined

        // Group key MSE observations cleanly if the dictated text doesn't already have bullet labels
        val hasLabels = joined.contains("Appearance:", ignoreCase = true) ||
            joined.contains("Mood", ignoreCase = true) && joined.contains(":")
        if (hasLabels) return joined

        val statements = splitIntoClinicalStatements(joined)
        val appearanceBehavior = mutableListOf<String>()
        val speech = mutableListOf<String>()
        val moodAffect = mutableListOf<String>()
        val thoughtPerception = mutableListOf<String>()
        val cognitionInsight = mutableListOf<String>()
        val other = mutableListOf<String>()

        for (s in statements) {
            val l = s.lowercase(Locale.US)
            when {
                l.contains("mood") || l.contains("affect") || l.contains("euthymic") ||
                    l.contains("anxious") || l.contains("depressed") || l.contains("labile") -> moodAffect.add(s)
                l.contains("speech") || l.contains("pressured") || l.contains("tone") -> speech.add(s)
                l.contains("thought") || l.contains("suicidal") || l.contains("homicidal") ||
                    l.contains("si") || l.contains("hi") || l.contains("hallucination") ||
                    l.contains("delusion") -> thoughtPerception.add(s)
                l.contains("oriented") || l.contains("alert") || l.contains("memory") ||
                    l.contains("cognition") || l.contains("insight") || l.contains("judgment") ||
                    l.contains("attention") -> cognitionInsight.add(s)
                l.contains("appearance") || l.contains("groomed") || l.contains("eye contact") ||
                    l.contains("cooperative") || l.contains("psychomotor") -> appearanceBehavior.add(s)
                else -> other.add(s)
            }
        }

        val structured = buildList {
            if (appearanceBehavior.isNotEmpty()) add("Appearance & Behavior: ${appearanceBehavior.joinToString(" ")}")
            if (speech.isNotEmpty()) add("Speech: ${speech.joinToString(" ")}")
            if (moodAffect.isNotEmpty()) add("Mood & Affect: ${moodAffect.joinToString(" ")}")
            if (thoughtPerception.isNotEmpty()) add("Thought & Risk: ${thoughtPerception.joinToString(" ")}")
            if (cognitionInsight.isNotEmpty()) add("Cognition, Insight & Judgment: ${cognitionInsight.joinToString(" ")}")
            if (other.isNotEmpty()) add(other.joinToString(" "))
        }
        return structured.joinToString("\n")
    }

    private fun formatDiagnosis(chunks: List<String>): String {
        if (chunks.isEmpty()) return ""
        val statements = chunks.flatMap { splitIntoClinicalStatements(it) }
        return if (statements.size > 1) {
            statements.joinToString("\n") { "• ${it.removePrefix("•").trim()}" }
        } else {
            chunks.joinToString("\n").trim()
        }
    }

    private fun formatPrescription(chunks: List<String>, preset: ClinicalTemplatePreset): String {
        if (chunks.isEmpty()) return ""
        val lines = chunks.flatMap { chunk ->
            chunk.split("\n").flatMap { line ->
                val clean = line.trim()
                if (clean.isEmpty()) emptyList()
                else clean.split(Regex("""(?<=[.;])\s+(?=(?:Tab|Cap|Rx|Start|Continue|Increase|Taper|Follow|[A-Z][a-z]+\s+\d))"""))
            }
        }.map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() }

        return if (lines.size > 1 || preset == ClinicalTemplatePreset.PSYCHIATRIC_ASSESSMENT) {
            lines.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n")
        } else {
            lines.joinToString("\n")
        }
    }
}
