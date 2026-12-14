package com.example.data.remote

import androidx.annotation.Keep
import com.example.model.AnalysisScope
import com.example.model.AppLanguage
import com.example.model.AuditFinding
import com.example.model.CategoryScores
import com.example.model.FindingCategory
import com.example.model.FindingSeverity
import com.example.model.RiskLevel
import com.example.model.VideoAuditReport
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredLanguage: String = "bn",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreAuditDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val videoId: String = "",
    val videoUrl: String = "",
    val videoTitle: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val languageCode: String = "bn",
    val analysisScope: String = AnalysisScope.FULL_VIDEO_MULTIMODAL.name,
    val overallRiskScore: Long = 0L,
    val riskLevel: String = RiskLevel.MEDIUM.name,
    val verdictHeadline: String = "",
    val executiveSummary: String = "",
    val categoryScores: Map<String, Any?> = emptyMap(),
    val findings: List<Map<String, Any?>> = emptyList(),
    val positiveSignals: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class FirestoreAuditRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeAuditHistory(userId: String): Flow<List<VideoAuditReport>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/audits"
        emitAll(
            db.collection("users").document(uid).collection("audits")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            FirestoreAuditDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toDomain()
                    }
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

    fun observeReport(userId: String, reportId: String): Flow<VideoAuditReport?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        require(reportId.isNotBlank()) { "Report ID must not be blank" }
        val path = "users/$uid/audits/$reportId"
        emitAll(
            db.collection("users").document(uid).collection("audits").document(reportId)
                .snapshots()
                .map { doc ->
                    if (!doc.exists()) {
                        null
                    } else {
                        doc.toObject(
                            FirestoreAuditDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toDomain()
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

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        preferredLanguage: AppLanguage
    ): Result<AppLanguage> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().ifBlank { "ClipAudit User" }.take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredLanguage" to preferredLanguage.code,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(preferredLanguage)
            } else {
                val remoteLang = snapshot.getString("preferredLanguage")
                Result.success(AppLanguage.fromCode(remoteLang))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredLanguage(userId: String, language: AppLanguage): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "preferredLanguage" to language.code,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveReport(userId: String, report: VideoAuditReport): Result<String> {
        var docPath = "users/$userId/audits"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(report.videoId.isNotBlank() && report.videoId.length <= 32) {
                "Invalid videoId length"
            }

            val docRef = db.collection("users").document(uid).collection("audits").document()
            docPath = docRef.path

            val findingsPayload = report.findings.take(30).map { f ->
                mapOf(
                    "category" to f.category.name,
                    "severity" to f.severity.name,
                    "timestamp" to f.timestamp.take(32),
                    "title" to f.title.take(200),
                    "description" to f.description.take(1000),
                    "evidenceQuote" to f.evidenceQuote.take(600),
                    "recommendation" to f.recommendation.take(600)
                )
            }

            val payload = mapOf(
                "userId" to uid,
                "videoId" to report.videoId.take(32),
                "videoUrl" to report.videoUrl.take(300),
                "videoTitle" to report.videoTitle.ifBlank { "YouTube Video" }.take(300),
                "channelName" to report.channelName.ifBlank { "YouTube" }.take(200),
                "thumbnailUrl" to report.thumbnailUrl.take(300),
                "languageCode" to report.language.code,
                "analysisScope" to report.analysisScope.name,
                "overallRiskScore" to report.overallRiskScore.coerceIn(0, 100),
                "riskLevel" to report.riskLevel.name,
                "verdictHeadline" to report.verdictHeadline.take(500),
                "executiveSummary" to report.executiveSummary.take(3000),
                "categoryScores" to mapOf(
                    "inconsistency" to report.categoryScores.inconsistency.coerceIn(0, 100),
                    "illegality" to report.categoryScores.illegality.coerceIn(0, 100),
                    "unethical" to report.categoryScores.unethical.coerceIn(0, 100),
                    "irregularity" to report.categoryScores.irregularity.coerceIn(0, 100)
                ),
                "findings" to findingsPayload,
                "positiveSignals" to report.positiveSignals.take(20).map { it.take(300) },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReport(userId: String, reportId: String): Result<Unit> {
        val path = "users/$userId/audits/$reportId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            require(reportId.isNotBlank()) { "Report ID must not be blank" }
            db.collection("users").document(uid).collection("audits").document(reportId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearHistory(userId: String): Result<Unit> {
        val path = "users/$userId/audits"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user clear." }
            val snapshot = db.collection("users").document(uid).collection("audits").get().await()
            if (!snapshot.isEmpty) {
                val batch = db.batch()
                snapshot.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}

private fun FirestoreAuditDoc.toDomain(): VideoAuditReport {
    val mappedFindings = findings.map { raw ->
        AuditFinding(
            category = FindingCategory.fromString(raw["category"] as? String),
            severity = FindingSeverity.fromString(raw["severity"] as? String),
            timestamp = (raw["timestamp"] as? String)?.ifBlank { "General" } ?: "General",
            title = (raw["title"] as? String).orEmpty(),
            description = (raw["description"] as? String).orEmpty(),
            evidenceQuote = (raw["evidenceQuote"] as? String).orEmpty(),
            recommendation = (raw["recommendation"] as? String).orEmpty()
        )
    }

    val scores = CategoryScores(
        inconsistency = (categoryScores["inconsistency"] as? Number)?.toInt() ?: 0,
        illegality = (categoryScores["illegality"] as? Number)?.toInt() ?: 0,
        unethical = (categoryScores["unethical"] as? Number)?.toInt() ?: 0,
        irregularity = (categoryScores["irregularity"] as? Number)?.toInt() ?: 0
    )

    return VideoAuditReport(
        id = id,
        userId = userId,
        videoId = videoId,
        videoUrl = videoUrl,
        videoTitle = videoTitle,
        channelName = channelName,
        thumbnailUrl = thumbnailUrl,
        analyzedAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        language = AppLanguage.fromCode(languageCode),
        analysisScope = AnalysisScope.fromString(analysisScope),
        overallRiskScore = overallRiskScore.toInt().coerceIn(0, 100),
        riskLevel = RiskLevel.fromString(riskLevel),
        verdictHeadline = verdictHeadline,
        executiveSummary = executiveSummary,
        categoryScores = scores,
        findings = mappedFindings,
        positiveSignals = positiveSignals
    )
}
