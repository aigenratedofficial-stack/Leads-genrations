package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.EmailAuditLog
import com.example.data.model.EmailStatus
import com.example.data.model.Lead
import com.example.data.model.LeadAiAnalysis
import com.example.data.model.LeadEmailDraft
import com.example.data.model.LeadResearch
import com.example.data.model.OutreachSettings
import com.example.data.model.ResearchStatus
import com.example.data.model.SuppressionEntry
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val SETTINGS_DOC_ID = "outreach_config"

class OutreachRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUid) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    fun observeLeads(userId: String): Flow<List<Lead>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/leads"
        emitAll(
            db.collection("users").document(uid).collection("leads")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Lead::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEmailLogs(userId: String): Flow<List<EmailAuditLog>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/emailLogs"
        emitAll(
            db.collection("users").document(uid).collection("emailLogs")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(EmailAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSuppressionList(userId: String): Flow<List<SuppressionEntry>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/suppression"
        emitAll(
            db.collection("users").document(uid).collection("suppression")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SuppressionEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSettings(userId: String): Flow<OutreachSettings?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/settings/$SETTINGS_DOC_ID"
        emitAll(
            db.collection("users").document(uid).collection("settings").document(SETTINGS_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(OutreachSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addLead(userId: String, lead: Lead): Result<String> {
        var docPath = "users/$userId/leads"
        return try {
            val uid = requireUserId(userId)
            require(lead.businessName.trim().isNotEmpty()) { "Business name is required." }
            val docRef = db.collection("users").document(uid).collection("leads").document()
            docPath = docRef.path
            docRef.set(lead.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addLeadsBatch(userId: String, leads: List<Lead>): Result<Int> {
        val path = "users/$userId/leads"
        return try {
            val uid = requireUserId(userId)
            val validLeads = leads.filter { it.businessName.trim().isNotEmpty() }
            if (validLeads.isEmpty()) return Result.success(0)

            // Firestore batch limit is 500 operations; chunk safely at 200
            var totalWritten = 0
            validLeads.chunked(200).forEach { chunk ->
                val batch = db.batch()
                val col = db.collection("users").document(uid).collection("leads")
                chunk.forEach { lead ->
                    val docRef = col.document()
                    batch.set(docRef, lead.toCreateMap(uid))
                }
                batch.commit().await()
                totalWritten += chunk.size
            }
            Result.success(totalWritten)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLeadResearchStatus(
        userId: String,
        leadId: String,
        status: ResearchStatus,
        errorMessage: String? = null
    ): Result<Unit> {
        val docPath = "users/$userId/leads/$leadId"
        return try {
            val uid = requireUserId(userId)
            require(leadId.isNotBlank()) { "Lead ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("leads").document(leadId)
            val updates = buildMap<String, Any> {
                put("researchStatus", status.name)
                if (!errorMessage.isNullOrBlank()) {
                    put("emailDraft", LeadEmailDraft(lastError = errorMessage).toFirestoreMap())
                }
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveLeadResearchAndEmail(
        userId: String,
        leadId: String,
        research: LeadResearch,
        analysis: LeadAiAnalysis,
        emailDraft: LeadEmailDraft,
        emailStatus: EmailStatus
    ): Result<Unit> {
        val docPath = "users/$userId/leads/$leadId"
        return try {
            val uid = requireUserId(userId)
            require(leadId.isNotBlank()) { "Lead ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("leads").document(leadId)
            val updates = mapOf(
                "researchStatus" to ResearchStatus.ANALYZED.name,
                "research" to research.toFirestoreMap(),
                "aiAnalysis" to analysis.toFirestoreMap(),
                "emailDraft" to emailDraft.toFirestoreMap(),
                "emailStatus" to emailStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateLeadEmail(
        userId: String,
        leadId: String,
        emailDraft: LeadEmailDraft,
        emailStatus: EmailStatus,
        followUpCount: Long? = null,
        updatedAnalysis: LeadAiAnalysis? = null
    ): Result<Unit> {
        val docPath = "users/$userId/leads/$leadId"
        return try {
            val uid = requireUserId(userId)
            require(leadId.isNotBlank()) { "Lead ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("leads").document(leadId)
            val updates = buildMap<String, Any> {
                put("emailDraft", emailDraft.toFirestoreMap())
                put("emailStatus", emailStatus.name)
                if (followUpCount != null) put("followUpCount", followUpCount.coerceIn(0L, 20L))
                if (updatedAnalysis != null) put("aiAnalysis", updatedAnalysis.toFirestoreMap())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateLeadStatusOnly(
        userId: String,
        leadId: String,
        emailStatus: EmailStatus
    ): Result<Unit> {
        val docPath = "users/$userId/leads/$leadId"
        return try {
            val uid = requireUserId(userId)
            require(leadId.isNotBlank()) { "Lead ID must not be blank." }
            db.collection("users").document(uid).collection("leads").document(leadId)
                .update(
                    mapOf(
                        "emailStatus" to emailStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteLead(userId: String, leadId: String): Result<Unit> {
        val docPath = "users/$userId/leads/$leadId"
        return try {
            val uid = requireUserId(userId)
            require(leadId.isNotBlank()) { "Lead ID must not be blank." }
            db.collection("users").document(uid).collection("leads").document(leadId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun appendEmailLog(userId: String, log: EmailAuditLog): Result<Unit> {
        var docPath = "users/$userId/emailLogs"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("emailLogs").document()
            docPath = docRef.path
            docRef.set(log.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addSuppressionEntry(userId: String, entry: SuppressionEntry): Result<Unit> {
        var docPath = "users/$userId/suppression"
        return try {
            val uid = requireUserId(userId)
            require(entry.email.trim().length >= 3) { "Valid email required for suppression list." }
            val docRef = db.collection("users").document(uid).collection("suppression").document()
            docPath = docRef.path
            docRef.set(entry.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeSuppressionEntry(userId: String, entryId: String): Result<Unit> {
        val docPath = "users/$userId/suppression/$entryId"
        return try {
            val uid = requireUserId(userId)
            require(entryId.isNotBlank()) { "Entry ID required." }
            db.collection("users").document(uid).collection("suppression").document(entryId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSettings(
        userId: String,
        settings: OutreachSettings,
        existsInFirestore: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId/settings/$SETTINGS_DOC_ID"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
                .collection("settings").document(SETTINGS_DOC_ID)
            if (existsInFirestore) {
                docRef.update(settings.toUpdateMap()).await()
            } else {
                docRef.set(settings.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
