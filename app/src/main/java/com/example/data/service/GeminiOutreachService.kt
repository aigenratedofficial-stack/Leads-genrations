package com.example.data.service

import android.util.Log
import com.example.data.model.Lead
import com.example.data.model.LeadAiAnalysis
import com.example.data.model.LeadResearch
import com.example.data.model.OutreachSettings
import com.example.data.model.ServiceCatalog
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiOutreachService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class AnalysisAndEmailResult(
    val analysis: LeadAiAnalysis,
    val emailSubject: String,
    val emailBody: String
)

data class GeneratedEmailResult(
    val subject: String,
    val body: String,
    val personalizationFacts: List<String>
)

class GeminiOutreachService {

    private val systemPrompt = content {
        text(
            """
            You are a senior B2B marketing strategist and personalized outreach writer helping a creative specialist pitch visual content services.
            STRICT FACTUALITY RULE:
            - NEVER invent ratings, review counts, awards, products, promotions, website details, or business claims that are NOT explicitly provided in the verified business data.
            - If a detail is marked "Unavailable", do NOT mention or fabricate it.
            SERVICE SELECTION RULE:
            - Select ONLY the 2 to 4 most genuinely relevant services from the provided service list for that specific business. Never pitch all services.
            EMAIL WRITING RULES:
            - Write a unique, natural, human-sounding email tailored to this exact business.
            - Mention the actual business name and only verified facts.
            - Identify one realistic creative or social media opportunity.
            - Avoid generic AI clichés ("I hope this email finds you well", "revolutionize", "skyrocket", "unleash", "elevate your brand to new heights").
            - Keep emails concise (90 to 150 words), friendly, scannable, and respectful with a low-pressure question CTA.
            - Never make unrealistic guarantees or fake claims.
            """.trimIndent()
        )
    }

    private val analysisAndEmailSchema = Schema.obj(
        properties = mapOf(
            "businessType" to Schema.string(description = "Specific type of business based on verified data"),
            "productsServices" to Schema.string(description = "Verified or clearly inferred products/services offered"),
            "marketingNeeds" to Schema.string(description = "Potential local and digital marketing requirements"),
            "visualContentNeeds" to Schema.string(description = "Specific visual/video creative assets this business would benefit from"),
            "problemsSolved" to Schema.string(description = "Concrete presentation or engagement challenges the recommended services address"),
            "analysisSummary" to Schema.string(description = "2-sentence executive summary of the business and outreach angle"),
            "recommendedServices" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 most relevant services strictly chosen from the provided allowed services list"
            ),
            "personalizationFacts" to Schema.array(
                items = Schema.string(),
                description = "Exact list of verified facts from the lead/research data used to personalize this email"
            ),
            "emailSubject" to Schema.string(description = "Interesting, natural, non-clickbait subject line mentioning the business"),
            "emailBody" to Schema.string(description = "Short, personalized, natural outreach email ending with the sender's signature")
        )
    )

    private val emailOnlySchema = Schema.obj(
        properties = mapOf(
            "subject" to Schema.string(description = "Engaging, natural, unique subject line"),
            "body" to Schema.string(description = "Concise, personalized email body with sender signature"),
            "personalizationFacts" to Schema.array(
                items = Schema.string(),
                description = "Verified business details referenced in this email"
            )
        )
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemPrompt,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryAnalysisModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, analysisAndEmailSchema)
    }
    private val fallbackAnalysisModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, analysisAndEmailSchema)
    }

    private val primaryEmailModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, emailOnlySchema)
    }
    private val fallbackEmailModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, emailOnlySchema)
    }

    suspend fun analyzeAndGenerateEmail(
        lead: Lead,
        research: LeadResearch,
        settings: OutreachSettings
    ): AnalysisAndEmailResult {
        val allowedServices = settings.enabledServices.ifEmpty { ServiceCatalog.DEFAULT_SERVICES }
        val prompt = buildString {
            appendLine("Analyze this business and write a unique personalized outreach email.")
            appendLine()
            appendLine("=== VERIFIED BUSINESS DATA (DO NOT INVENT ANYTHING MARKED UNAVAILABLE) ===")
            append(formatVerifiedFacts(lead, research))
            appendLine()
            appendLine("=== ALLOWED SERVICES CATALOG (PICK ONLY 2-4 MOST RELEVANT) ===")
            allowedServices.forEachIndexed { i, service -> appendLine("${i + 1}. $service") }
            appendLine()
            appendLine("=== SENDER SIGNATURE ===")
            appendLine("Name: ${settings.senderName.ifBlank { "Yash" }}")
            appendLine("Role: ${settings.senderTitle.ifBlank { "Video Editor & Graphic Designer" }}")
        }

        val jsonText = streamJsonWithFallback(primaryAnalysisModel, fallbackAnalysisModel, prompt)
        val json = JSONObject(jsonText)

        val recommended = json.optJSONArray("recommendedServices")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty().filter { rec ->
            allowedServices.any { it.equals(rec, ignoreCase = true) }
        }.ifEmpty {
            json.optJSONArray("recommendedServices")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            }.orEmpty().take(3)
        }

        val facts = json.optJSONArray("personalizationFacts")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty()

        val analysis = LeadAiAnalysis(
            businessType = json.optString("businessType").take(300),
            productsServices = json.optString("productsServices").take(1000),
            marketingNeeds = json.optString("marketingNeeds").take(1200),
            visualContentNeeds = json.optString("visualContentNeeds").take(1200),
            problemsSolved = json.optString("problemsSolved").take(1200),
            summary = json.optString("analysisSummary").take(2000),
            recommendedServices = recommended.take(6),
            personalizationFacts = facts.take(12)
        )

        return AnalysisAndEmailResult(
            analysis = analysis,
            emailSubject = json.optString("emailSubject").trim().take(300),
            emailBody = json.optString("emailBody").trim().take(8000)
        )
    }

    suspend fun regeneratePersonalizedEmail(
        lead: Lead,
        settings: OutreachSettings,
        customAngle: String = ""
    ): GeneratedEmailResult {
        val allowedServices = lead.aiAnalysis?.recommendedServices
            ?.takeIf { it.isNotEmpty() }
            ?: settings.enabledServices.ifEmpty { ServiceCatalog.DEFAULT_SERVICES }.take(4)

        val prompt = buildString {
            appendLine("Write a fresh, completely different personalized outreach email for this business.")
            if (customAngle.isNotBlank()) {
                appendLine("Special user direction: $customAngle")
            }
            appendLine()
            appendLine("=== VERIFIED BUSINESS DATA ===")
            append(formatVerifiedFacts(lead, lead.research ?: LeadResearch()))
            lead.aiAnalysis?.let { ai ->
                appendLine()
                appendLine("=== EXISTING AI ANALYSIS ===")
                appendLine("Business Type: ${ai.businessType}")
                appendLine("Visual Content Needs: ${ai.visualContentNeeds}")
                appendLine("Problems Solved: ${ai.problemsSolved}")
            }
            appendLine()
            appendLine("Focus services: ${allowedServices.joinToString(", ")}")
            if (!lead.emailDraft?.subject.isNullOrBlank()) {
                appendLine("Previous subject to avoid repeating verbatim: ${lead.emailDraft?.subject}")
            }
            appendLine("Sender Name: ${settings.senderName.ifBlank { "Yash" }}")
            appendLine("Sender Title: ${settings.senderTitle.ifBlank { "Video Editor & Graphic Designer" }}")
        }

        val jsonText = streamJsonWithFallback(primaryEmailModel, fallbackEmailModel, prompt)
        val json = JSONObject(jsonText)
        val facts = json.optJSONArray("personalizationFacts")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty()

        return GeneratedEmailResult(
            subject = json.optString("subject").trim().take(300),
            body = json.optString("body").trim().take(8000),
            personalizationFacts = facts.take(12)
        )
    }

    suspend fun generateFollowUpEmail(
        lead: Lead,
        settings: OutreachSettings,
        daysSinceSent: Long
    ): GeneratedEmailResult {
        val prompt = buildString {
            appendLine("Write a polite, brief follow-up email because the recipient has not replied after $daysSinceSent days.")
            appendLine("Keep it under 90 words, warm, non-pushy, referencing the previous email naturally and offering one simple next step.")
            appendLine("Include a respectful line letting them know they can reply 'no thanks' if they prefer not to hear further.")
            appendLine()
            appendLine("=== VERIFIED BUSINESS DATA ===")
            append(formatVerifiedFacts(lead, lead.research ?: LeadResearch()))
            appendLine()
            appendLine("=== PREVIOUS EMAIL SENT ===")
            appendLine("Previous Subject: ${lead.emailDraft?.subject.orEmpty().ifBlank { "Unavailable" }}")
            appendLine("Previous Body:\n${lead.emailDraft?.body.orEmpty().ifBlank { "Unavailable" }}")
            appendLine()
            appendLine("Sender Name: ${settings.senderName.ifBlank { "Yash" }}")
            appendLine("Sender Title: ${settings.senderTitle.ifBlank { "Video Editor & Graphic Designer" }}")
        }

        val jsonText = streamJsonWithFallback(primaryEmailModel, fallbackEmailModel, prompt)
        val json = JSONObject(jsonText)
        val facts = json.optJSONArray("personalizationFacts")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty()

        return GeneratedEmailResult(
            subject = json.optString("subject").trim().take(300),
            body = json.optString("body").trim().take(8000),
            personalizationFacts = facts.take(12)
        )
    }

    private fun formatVerifiedFacts(lead: Lead, research: LeadResearch): String = buildString {
        appendLine("Business Name: ${lead.businessName}")
        appendLine("Category: ${lead.category.ifBlank { "Unavailable" }}")
        appendLine("Location: ${lead.location.ifBlank { "Unavailable" }}")
        appendLine("Address: ${research.verifiedAddress.ifBlank { lead.address }.ifBlank { "Unavailable" }}")
        appendLine("Phone: ${research.verifiedPhone.ifBlank { lead.phone }.ifBlank { "Unavailable" }}")
        appendLine("Website: ${research.verifiedWebsite.ifBlank { lead.website }.ifBlank { "Unavailable" }}")
        appendLine(
            "Google Rating: " + if (research.googleRating >= 0.0) {
                "${research.googleRating} / 5.0"
            } else {
                "Unavailable"
            }
        )
        appendLine(
            "Google Reviews Count: " + if (research.reviewCount >= 0L) {
                research.reviewCount.toString()
            } else {
                "Unavailable"
            }
        )
        appendLine("Opening Hours: ${research.openingHours.ifBlank { "Unavailable" }}")
        appendLine("Google Places Description: ${research.businessDescription.ifBlank { "Unavailable" }}")
        appendLine("Public Website Summary: ${research.websiteSummary.ifBlank { "Unavailable" }}")
        appendLine("Research Data Source: ${research.source.ifBlank { "Lead Input Only" }}")
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): String {
        val raw = runWithFallback(primary, fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (raw.isBlank()) {
            throw IllegalStateException("Gemini returned an empty structured response.")
        }
        return raw
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
