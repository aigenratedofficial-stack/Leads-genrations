package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object ServiceCatalog {
    val DEFAULT_SERVICES: List<String> = listOf(
        "Professional Video Editing",
        "Instagram Reels Editing",
        "AI Poster Designing",
        "Social Media Creative Designing",
        "Professional Advertisement Designing",
        "Thumbnail Designing",
        "AI Banner Designing",
        "Graphic Design",
        "Product Promotional Designs",
        "Social Media Marketing Creatives"
    )
}

enum class ResearchStatus(val label: String) {
    PENDING("Pending"),
    RESEARCHING("Researching"),
    ANALYZED("Analyzed"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): ResearchStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class EmailStatus(val label: String) {
    PENDING("Pending"),
    DRAFT_GENERATED("Draft Ready"),
    APPROVED("Approved"),
    SENT("Sent"),
    FAILED("Failed"),
    REPLIED("Replied"),
    UNSUBSCRIBED("Unsubscribed"),
    DO_NOT_CONTACT("Do Not Contact"),
    DUPLICATE("Duplicate");

    companion object {
        fun fromRaw(raw: String?): EmailStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class SendingMode(val label: String) {
    MANUAL_APPROVAL("Manual Approval"),
    AUTOMATIC("Automatic Sending");

    companion object {
        fun fromRaw(raw: String?): SendingMode =
            entries.firstOrNull { it.name == raw } ?: MANUAL_APPROVAL
    }
}

enum class DeliveryStatus(val label: String) {
    SENT("Sent"),
    FAILED("Failed"),
    BLOCKED_SUPPRESSED("Blocked (Suppressed)"),
    BLOCKED_DUPLICATE("Blocked (Duplicate)"),
    BLOCKED_LIMIT("Blocked (Daily Limit)");

    companion object {
        fun fromRaw(raw: String?): DeliveryStatus =
            entries.firstOrNull { it.name == raw } ?: FAILED
    }
}

enum class SuppressionReason(val label: String) {
    UNSUBSCRIBED("Unsubscribed"),
    NEGATIVE_REPLY("Negative Reply"),
    MANUAL_BLOCK("Manual Suppression"),
    BOUNCED("Bounced / Invalid");

    companion object {
        fun fromRaw(raw: String?): SuppressionReason =
            entries.firstOrNull { it.name == raw } ?: MANUAL_BLOCK
    }
}

@Keep
@IgnoreExtraProperties
data class LeadResearch(
    val source: String = "",
    val placeId: String = "",
    val googleMapsUrl: String = "",
    val verifiedAddress: String = "",
    val verifiedPhone: String = "",
    val verifiedWebsite: String = "",
    val googleRating: Double = -1.0,
    val reviewCount: Long = -1L,
    val openingHours: String = "",
    val businessDescription: String = "",
    val websiteSummary: String = ""
) {
    fun toFirestoreMap(): Map<String, Any> = buildMap {
        if (source.isNotBlank()) put("source", source.take(200))
        if (placeId.isNotBlank()) put("placeId", placeId.take(200))
        if (googleMapsUrl.isNotBlank()) put("googleMapsUrl", googleMapsUrl.take(500))
        if (verifiedAddress.isNotBlank()) put("verifiedAddress", verifiedAddress.take(400))
        if (verifiedPhone.isNotBlank()) put("verifiedPhone", verifiedPhone.take(60))
        if (verifiedWebsite.isNotBlank()) put("verifiedWebsite", verifiedWebsite.take(500))
        put("googleRating", googleRating.coerceIn(-1.0, 5.0))
        put("reviewCount", reviewCount.coerceIn(-1L, 10_000_000L))
        if (openingHours.isNotBlank()) put("openingHours", openingHours.take(1000))
        if (businessDescription.isNotBlank()) put("businessDescription", businessDescription.take(1500))
        if (websiteSummary.isNotBlank()) put("websiteSummary", websiteSummary.take(2000))
    }
}

@Keep
@IgnoreExtraProperties
data class LeadAiAnalysis(
    val businessType: String = "",
    val productsServices: String = "",
    val marketingNeeds: String = "",
    val visualContentNeeds: String = "",
    val problemsSolved: String = "",
    val summary: String = "",
    val recommendedServices: List<String> = emptyList(),
    val personalizationFacts: List<String> = emptyList()
) {
    fun toFirestoreMap(): Map<String, Any> = buildMap {
        if (businessType.isNotBlank()) put("businessType", businessType.take(300))
        if (productsServices.isNotBlank()) put("productsServices", productsServices.take(1000))
        if (marketingNeeds.isNotBlank()) put("marketingNeeds", marketingNeeds.take(1200))
        if (visualContentNeeds.isNotBlank()) put("visualContentNeeds", visualContentNeeds.take(1200))
        if (problemsSolved.isNotBlank()) put("problemsSolved", problemsSolved.take(1200))
        if (summary.isNotBlank()) put("summary", summary.take(2000))
        put("recommendedServices", recommendedServices.take(10).map { it.take(120) })
        put("personalizationFacts", personalizationFacts.take(15).map { it.take(240) })
    }
}

@Keep
@IgnoreExtraProperties
data class LeadEmailDraft(
    val subject: String = "",
    val body: String = "",
    val followUpSubject: String = "",
    val followUpBody: String = "",
    val lastError: String = "",
    val lastSentMessageId: String = "",
    val sentAtEpochMs: Long = 0L,
    val lastFollowUpAtEpochMs: Long = 0L
) {
    fun toFirestoreMap(): Map<String, Any> = buildMap {
        if (subject.isNotBlank()) put("subject", subject.take(300))
        if (body.isNotBlank()) put("body", body.take(8000))
        if (followUpSubject.isNotBlank()) put("followUpSubject", followUpSubject.take(300))
        if (followUpBody.isNotBlank()) put("followUpBody", followUpBody.take(8000))
        if (lastError.isNotBlank()) put("lastError", lastError.take(1000))
        if (lastSentMessageId.isNotBlank()) put("lastSentMessageId", lastSentMessageId.take(200))
        if (sentAtEpochMs > 0L) put("sentAtEpochMs", sentAtEpochMs)
        if (lastFollowUpAtEpochMs > 0L) put("lastFollowUpAtEpochMs", lastFollowUpAtEpochMs)
    }
}

@Keep
@IgnoreExtraProperties
data class Lead(
    @DocumentId val id: String = "",
    val userId: String = "",
    val businessName: String = "",
    val email: String = "",
    val phone: String = "",
    val website: String = "",
    val address: String = "",
    val location: String = "",
    val category: String = "",
    val sampleData: Boolean = false,
    val duplicateFlag: Boolean = false,
    val duplicateOfEmail: String = "",
    val researchStatus: String = ResearchStatus.PENDING.name,
    val emailStatus: String = EmailStatus.PENDING.name,
    val followUpCount: Long = 0L,
    val research: LeadResearch? = null,
    val aiAnalysis: LeadAiAnalysis? = null,
    val emailDraft: LeadEmailDraft? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedResearchStatus: ResearchStatus get() = ResearchStatus.fromRaw(researchStatus)
    val parsedEmailStatus: EmailStatus get() = EmailStatus.fromRaw(emailStatus)

    val effectiveWebsite: String
        get() = research?.verifiedWebsite?.takeIf { it.isNotBlank() } ?: website

    val effectivePhone: String
        get() = research?.verifiedPhone?.takeIf { it.isNotBlank() } ?: phone

    val effectiveAddress: String
        get() = research?.verifiedAddress?.takeIf { it.isNotBlank() } ?: address

    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("businessName", businessName.trim().take(200))
        put("email", email.trim().lowercase().take(254))
        if (phone.isNotBlank()) put("phone", phone.trim().take(50))
        if (website.isNotBlank()) put("website", website.trim().take(500))
        if (address.isNotBlank()) put("address", address.trim().take(400))
        if (location.isNotBlank()) put("location", location.trim().take(200))
        if (category.isNotBlank()) put("category", category.trim().take(120))
        put("sampleData", sampleData)
        put("duplicateFlag", duplicateFlag)
        if (duplicateOfEmail.isNotBlank()) put("duplicateOfEmail", duplicateOfEmail.trim().lowercase().take(254))
        put("researchStatus", ResearchStatus.fromRaw(researchStatus).name)
        put("emailStatus", EmailStatus.fromRaw(emailStatus).name)
        put("followUpCount", followUpCount.coerceIn(0L, 20L))
        research?.let { put("research", it.toFirestoreMap()) }
        aiAnalysis?.let { put("aiAnalysis", it.toFirestoreMap()) }
        emailDraft?.let { put("emailDraft", it.toFirestoreMap()) }
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class EmailAuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val leadId: String = "",
    val businessName: String = "",
    val recipientEmail: String = "",
    val senderEmail: String = "",
    val subject: String = "",
    val bodyPreview: String = "",
    val deliveryStatus: String = DeliveryStatus.SENT.name,
    val emailType: String = "INITIAL",
    val gmailMessageId: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedDeliveryStatus: DeliveryStatus get() = DeliveryStatus.fromRaw(deliveryStatus)

    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("leadId", leadId.take(128))
        put("businessName", businessName.take(200).ifBlank { "Unknown Business" })
        put("recipientEmail", recipientEmail.trim().lowercase().take(254).ifBlank { "unknown" })
        put("senderEmail", senderEmail.trim().lowercase().take(254))
        put("subject", subject.take(300).ifBlank { "(No Subject)" })
        if (bodyPreview.isNotBlank()) put("bodyPreview", bodyPreview.take(1000))
        put("deliveryStatus", DeliveryStatus.fromRaw(deliveryStatus).name)
        put("emailType", if (emailType == "FOLLOW_UP") "FOLLOW_UP" else "INITIAL")
        if (gmailMessageId.isNotBlank()) put("gmailMessageId", gmailMessageId.take(200))
        if (errorMessage.isNotBlank()) put("errorMessage", errorMessage.take(1000))
        put("createdAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class SuppressionEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val reason: String = SuppressionReason.UNSUBSCRIBED.name,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedReason: SuppressionReason get() = SuppressionReason.fromRaw(reason)

    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("email", email.trim().lowercase().take(254))
        put("reason", SuppressionReason.fromRaw(reason).name)
        if (notes.isNotBlank()) put("notes", notes.trim().take(500))
        put("createdAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class OutreachSettings(
    @DocumentId val id: String = "outreach_config",
    val userId: String = "",
    val senderName: String = "Yash",
    val senderTitle: String = "Video Editor & Graphic Designer",
    val connectedGmail: String = "",
    val sendingEnabled: Boolean = false,
    val sendingMode: String = SendingMode.MANUAL_APPROVAL.name,
    val dailySendLimit: Long = 50L,
    val sendIntervalSeconds: Long = 30L,
    val followUpAfterDays: Long = 5L,
    val analyzeWebsitesEnabled: Boolean = true,
    val enabledServices: List<String> = ServiceCatalog.DEFAULT_SERVICES,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedSendingMode: SendingMode get() = SendingMode.fromRaw(sendingMode)

    fun toCreateMap(uid: String): Map<String, Any> = buildMap {
        put("userId", uid)
        put("senderName", senderName.trim().take(100).ifBlank { "Yash" })
        put("senderTitle", senderTitle.trim().take(120))
        if (connectedGmail.isNotBlank()) put("connectedGmail", connectedGmail.trim().lowercase().take(254))
        put("sendingEnabled", sendingEnabled)
        put("sendingMode", SendingMode.fromRaw(sendingMode).name)
        put("dailySendLimit", dailySendLimit.coerceIn(1L, 500L))
        put("sendIntervalSeconds", sendIntervalSeconds.coerceIn(5L, 3600L))
        put("followUpAfterDays", followUpAfterDays.coerceIn(1L, 60L))
        put("analyzeWebsitesEnabled", analyzeWebsitesEnabled)
        put("enabledServices", enabledServices.take(15))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }

    fun toUpdateMap(): Map<String, Any> = buildMap {
        put("senderName", senderName.trim().take(100).ifBlank { "Yash" })
        put("senderTitle", senderTitle.trim().take(120))
        if (connectedGmail.isNotBlank()) put("connectedGmail", connectedGmail.trim().lowercase().take(254))
        put("sendingEnabled", sendingEnabled)
        put("sendingMode", SendingMode.fromRaw(sendingMode).name)
        put("dailySendLimit", dailySendLimit.coerceIn(1L, 500L))
        put("sendIntervalSeconds", sendIntervalSeconds.coerceIn(5L, 3600L))
        put("followUpAfterDays", followUpAfterDays.coerceIn(1L, 60L))
        put("analyzeWebsitesEnabled", analyzeWebsitesEnabled)
        put("enabledServices", enabledServices.take(15))
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

object SampleLeadsFactory {
    fun buildDemoLeads(): List<Lead> = listOf(
        Lead(
            businessName = "ABC Restaurant",
            email = "abc@example.com",
            phone = "+91 98250 11223",
            website = "",
            address = "Ring Road, Surat",
            location = "Surat, Gujarat",
            category = "Restaurant",
            sampleData = true
        ),
        Lead(
            businessName = "Aura Dental Studio",
            email = "care@auradental.example.com",
            phone = "+91 98201 44556",
            website = "https://auradental.example.com",
            address = "Bandra West, Mumbai",
            location = "Mumbai, Maharashtra",
            category = "Healthcare & Dental",
            sampleData = true
        ),
        Lead(
            businessName = "Zenith Fitness Club",
            email = "hello@zenithfitness.example.com",
            phone = "+91 98980 77889",
            website = "",
            address = "SG Highway, Ahmedabad",
            location = "Ahmedabad, Gujarat",
            category = "Fitness & Gym",
            sampleData = true
        ),
        Lead(
            businessName = "Craft & Roast Coffee",
            email = "team@craftroast.example.com",
            phone = "+91 97650 33445",
            website = "",
            address = "Koregaon Park, Pune",
            location = "Pune, Maharashtra",
            category = "Cafe & Bakery",
            sampleData = true
        ),
        Lead(
            businessName = "Velvet Loom Boutique",
            email = "studio@velvetloom.example.com",
            phone = "+91 98791 66778",
            website = "",
            address = "Vesu, Surat",
            location = "Surat, Gujarat",
            category = "Fashion & Retail",
            sampleData = true
        )
    )
}
