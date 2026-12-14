package com.example.data.ai

import android.util.Log
import com.example.model.AnalysisScope
import com.example.model.AppLanguage
import com.example.model.AuditFinding
import com.example.model.AuditFocus
import com.example.model.CategoryScores
import com.example.model.FindingCategory
import com.example.model.FindingSeverity
import com.example.model.FollowUpMessage
import com.example.model.RiskLevel
import com.example.model.VideoAuditReport
import com.example.model.VideoMetadata
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "VideoAuditAiService"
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
    "deadline exceeded",
)

class VideoAuditAiService {

    private val auditReportSchema = Schema.obj(
        properties = mapOf(
            "overallRiskScore" to Schema.integer(
                description = "Overall risk score from 0 (completely safe/compliant) to 100 (severely illegal/harmful/fraudulent)."
            ),
            "riskLevel" to Schema.enumeration(
                values = listOf("SAFE", "LOW", "MEDIUM", "HIGH", "CRITICAL"),
                description = "Overall classification of the video risk."
            ),
            "verdictHeadline" to Schema.string(
                description = "Concise one-line verdict in the requested language."
            ),
            "executiveSummary" to Schema.string(
                description = "2 to 4 clear sentences summarizing key observations across accuracy, legality, ethics, and policy compliance."
            ),
            "categoryScores" to Schema.obj(
                properties = mapOf(
                    "inconsistency" to Schema.integer(description = "0-100 risk score for factual/logical inconsistencies or contradictions"),
                    "illegality" to Schema.integer(description = "0-100 risk score for illegal activities, copyright infringement, fraud, or prohibited harm"),
                    "unethical" to Schema.integer(description = "0-100 risk score for unethical behavior, hate speech, harassment, or deception"),
                    "irregularity" to Schema.integer(description = "0-100 risk score for platform policy irregularities, clickbait, or undisclosed promotion")
                )
            ),
            "findings" to Schema.array(
                description = "List of concrete, evidence-based issues observed. Empty if the video is completely clean.",
                items = Schema.obj(
                    properties = mapOf(
                        "category" to Schema.enumeration(
                            values = listOf("INCONSISTENCY", "ILLEGAL", "UNETHICAL", "IRREGULARITY")
                        ),
                        "severity" to Schema.enumeration(
                            values = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL")
                        ),
                        "timestamp" to Schema.string(
                            description = "MM:SS timestamp where the issue occurs, or 'General' if video-wide."
                        ),
                        "title" to Schema.string(description = "Short title of the detected issue"),
                        "description" to Schema.string(description = "Clear explanation of why this is an inconsistency, illegal act, unethical conduct, or irregularity."),
                        "evidenceQuote" to Schema.string(description = "Direct quote, visual cue, or metadata evidence observed in the video."),
                        "recommendation" to Schema.string(description = "Practical action or caution for viewers or moderators.")
                    )
                )
            ),
            "positiveSignals" to Schema.array(
                description = "Objective positive or compliant aspects observed in the video.",
                items = Schema.string()
            )
        )
    )

    private val auditSystemInstruction = content {
        text(
            """
            You are ClipAudit, an objective, forensic YouTube video integrity, legal-compliance, and ethics auditor.
            Your job is to inspect YouTube videos carefully and detect:
            1. INCONSISTENCY (অসঙ্গতি): Factual inaccuracies, self-contradictions, manipulated claims, misleading edits, or title/thumbnail mismatch with actual content.
            2. ILLEGAL (অবৈধ): Scams, fraud, phishing, piracy/copyright violations, dangerous/illegal acts, illicit goods, defamation, or unlawful advice.
            3. UNETHICAL (অনৈতিক): Hate speech, harassment, exploitation, privacy invasion, emotional manipulation, misinformation harming public safety, or deceptive endorsements.
            4. IRREGULARITY (অনিয়ম): Undisclosed paid promotions, spam/engagement bait, community guideline violations, unverified medical/financial claims without disclaimers, or clickbait.

            Be strict about evidence and fair in assessment:
            - Never invent violations if the video is genuinely educational, benign, or compliant. In that case return riskLevel SAFE or LOW with an empty or minimal findings list and list positiveSignals.
            - Cite concrete timestamps (MM:SS) and specific spoken/visual evidence whenever possible.
            - Respond strictly in the user's requested output language (Bengali or English).
            """.trimIndent()
        )
    }

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = auditReportSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = auditSystemInstruction
        )
    }

    private val fallbackStructuredModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = auditSystemInstruction
        )
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = auditSystemInstruction
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = auditSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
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

    private fun isAppCheckOrAuthError(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        return "app check" in message || "403" in message || "401" in message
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
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeVideo(
        metadata: VideoMetadata,
        language: AppLanguage,
        focus: AuditFocus,
        onStatusProgress: (String) -> Unit
    ): VideoAuditReport {
        val promptText = buildAuditPrompt(metadata, language, focus)

        var analysisScope = AnalysisScope.FULL_VIDEO_MULTIMODAL
        val jsonString = try {
            onStatusProgress(
                if (language == AppLanguage.BENGALI) {
                    "ভিডিওর অডিও, দৃশ্য ও তথ্য বিশ্লেষণ করা হচ্ছে..."
                } else {
                    "Analyzing video frames, audio, and claims..."
                }
            )
            val multimodalContent = content {
                fileData(uri = metadata.canonicalUrl, mimeType = "video/mp4")
                text(promptText)
            }
            streamStructuredJson(multimodalContent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // If App Check / auth / timeout failed, propagate transparently.
            val canFallbackToMetadata = !isAppCheckOrAuthError(e) &&
                e !is TimeoutCancellationException &&
                (metadata.descriptionSnippet.isNotBlank() ||
                    metadata.transcriptSnippet.isNotBlank() ||
                    !metadata.title.startsWith("YouTube Video ("))

            if (!canFallbackToMetadata) {
                throw e
            }

            Log.w(TAG, "Direct video URL ingestion failed; auditing fetched metadata & transcript", e)
            analysisScope = AnalysisScope.METADATA_AND_TRANSCRIPT
            onStatusProgress(
                if (language == AppLanguage.BENGALI) {
                    "ভিডিওর মেটাডাটা ও ক্যাপশন বিশ্লেষণ করা হচ্ছে..."
                } else {
                    "Analyzing fetched video metadata & transcript..."
                }
            )
            val metadataOnlyContent = content {
                text(
                    promptText + "\n\nNote: Direct video stream could not be opened; perform your audit strictly from the verified title, channel, description, and timestamped captions provided above without guessing unseen visual frames."
                )
            }
            streamStructuredJson(metadataOnlyContent)
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI model returned an empty audit report.")
        }

        return parseReportJson(
            jsonString = jsonString,
            metadata = metadata,
            language = language,
            analysisScope = analysisScope
        )
    }

    private suspend fun streamStructuredJson(promptContent: Content): String {
        return runWithFallback(
            primary = primaryStructuredModel,
            fallback = fallbackStructuredModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
    }

    fun streamFollowUp(
        report: VideoAuditReport,
        history: List<FollowUpMessage>,
        question: String
    ): Flow<String> = flow {
        val langInstruction = if (report.language == AppLanguage.BENGALI) {
            "Answer concisely and clearly in Bengali (বাংলা)."
        } else {
            "Answer concisely and clearly in English."
        }

        val contextBlock = buildString {
            appendLine("Audited YouTube Video: ${report.videoTitle}")
            appendLine("Channel: ${report.channelName}")
            appendLine("URL: ${report.videoUrl}")
            appendLine("Overall Risk: ${report.riskLevel.name} (${report.overallRiskScore}/100)")
            appendLine("Verdict: ${report.verdictHeadline}")
            appendLine("Summary: ${report.executiveSummary}")
            if (report.findings.isNotEmpty()) {
                appendLine("Key Findings:")
                report.findings.forEachIndexed { index, f ->
                    appendLine("${index + 1}. [${f.category.name}/${f.severity.name} @ ${f.timestamp}] ${f.title}: ${f.description}")
                }
            }
        }

        val chatHistory = buildList {
            add(content("user") { text("Here is the audit report context:\n$contextBlock\n$langInstruction") })
            add(content("model") { text("Understood. Ask me anything about this video's audit findings, legality, ethics, or inconsistencies.") })
            history.forEach { msg ->
                add(content(if (msg.isUser) "user" else "model") { text(msg.text) })
            }
        }

        val reply = runWithFallback(
            primary = primaryChatModel,
            fallback = fallbackChatModel
        ) { model ->
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(question).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                }
            }
            accumulated.toString()
        }
        emit(reply)
    }

    private fun buildAuditPrompt(
        metadata: VideoMetadata,
        language: AppLanguage,
        focus: AuditFocus
    ): String {
        val outputLang = if (language == AppLanguage.BENGALI) {
            "Bengali (বাংলা) for all human-readable fields (verdictHeadline, executiveSummary, title, description, evidenceQuote, recommendation, positiveSignals). Keep enum values (riskLevel, category, severity) in English uppercase as required by schema."
        } else {
            "English for all human-readable fields."
        }

        val focusInstruction = when (focus) {
            AuditFocus.ALL -> "Evaluate all four pillars equally: Inconsistencies (অসঙ্গতি), Illegalities (অবৈধতা), Unethical conduct (অনৈতিকতা), and Irregularities (অনিয়ম)."
            AuditFocus.INCONSISTENCY -> "Prioritize detecting factual/logical inconsistencies, contradictions, misinformation, and title-content mismatches, while still flagging any major illegal/unethical/irregular issues."
            AuditFocus.ILLEGAL -> "Prioritize detecting illegal acts, copyright/piracy issues, financial fraud/scams, defamation, or unlawful instructions, while still noting other pillars."
            AuditFocus.UNETHICAL -> "Prioritize detecting unethical practices, hate speech, harassment, privacy violations, exploitation, or deceptive manipulation, while still noting other pillars."
            AuditFocus.IRREGULARITY -> "Prioritize detecting YouTube policy irregularities, undisclosed sponsorships, clickbait, unverified health/finance claims, or spam patterns, while still noting other pillars."
        }

        return buildString {
            appendLine("Perform a comprehensive integrity, legal, ethical, and policy audit on this YouTube video.")
            appendLine("Output Language Requirement: $outputLang")
            appendLine("Audit Focus: $focusInstruction")
            appendLine()
            appendLine("Video Reference Metadata:")
            appendLine("- Canonical URL: ${metadata.canonicalUrl}")
            appendLine("- Video ID: ${metadata.videoId}")
            appendLine("- Title: ${metadata.title}")
            appendLine("- Channel: ${metadata.channelName}")
            if (metadata.descriptionSnippet.isNotBlank()) {
                appendLine("- Description Excerpt:\n${metadata.descriptionSnippet}")
            }
            if (metadata.transcriptSnippet.isNotBlank()) {
                appendLine("- Timestamped Captions Excerpt:\n${metadata.transcriptSnippet}")
            }
        }
    }

    private fun parseReportJson(
        jsonString: String,
        metadata: VideoMetadata,
        language: AppLanguage,
        analysisScope: AnalysisScope
    ): VideoAuditReport {
        val root = JSONObject(jsonString)
        val overallScore = root.optInt("overallRiskScore", 0).coerceIn(0, 100)
        val riskLevel = RiskLevel.fromString(root.optString("riskLevel"))
        val verdictHeadline = root.optString("verdictHeadline", "")
        val executiveSummary = root.optString("executiveSummary", "")

        val scoresObj = root.optJSONObject("categoryScores")
        val categoryScores = CategoryScores(
            inconsistency = (scoresObj?.optInt("inconsistency", 0) ?: 0).coerceIn(0, 100),
            illegality = (scoresObj?.optInt("illegality", 0) ?: 0).coerceIn(0, 100),
            unethical = (scoresObj?.optInt("unethical", 0) ?: 0).coerceIn(0, 100),
            irregularity = (scoresObj?.optInt("irregularity", 0) ?: 0).coerceIn(0, 100)
        )

        val findingsArray = root.optJSONArray("findings") ?: JSONArray()
        val findings = buildList {
            for (i in 0 until findingsArray.length()) {
                val item = findingsArray.optJSONObject(i) ?: continue
                val title = item.optString("title", "").trim()
                val desc = item.optString("description", "").trim()
                if (title.isBlank() && desc.isBlank()) continue
                add(
                    AuditFinding(
                        category = FindingCategory.fromString(item.optString("category")),
                        severity = FindingSeverity.fromString(item.optString("severity")),
                        timestamp = item.optString("timestamp", "General").ifBlank { "General" },
                        title = title,
                        description = desc,
                        evidenceQuote = item.optString("evidenceQuote", "").trim(),
                        recommendation = item.optString("recommendation", "").trim()
                    )
                )
            }
        }

        val positiveArray = root.optJSONArray("positiveSignals") ?: JSONArray()
        val positives = buildList {
            for (i in 0 until positiveArray.length()) {
                val text = positiveArray.optString(i, "").trim()
                if (text.isNotBlank()) add(text)
            }
        }

        return VideoAuditReport(
            videoId = metadata.videoId,
            videoUrl = metadata.canonicalUrl,
            videoTitle = metadata.title,
            channelName = metadata.channelName,
            thumbnailUrl = metadata.thumbnailUrl,
            analyzedAtMillis = System.currentTimeMillis(),
            language = language,
            analysisScope = analysisScope,
            overallRiskScore = overallScore,
            riskLevel = riskLevel,
            verdictHeadline = verdictHeadline,
            executiveSummary = executiveSummary,
            categoryScores = categoryScores,
            findings = findings,
            positiveSignals = positives
        )
    }
}
