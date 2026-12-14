package com.example.model

enum class AppLanguage(val code: String) {
    BENGALI("bn"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: BENGALI
    }
}

enum class AuditFocus {
    ALL,
    INCONSISTENCY,
    ILLEGAL,
    UNETHICAL,
    IRREGULARITY
}

enum class RiskLevel {
    SAFE,
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    companion object {
        fun fromString(value: String?): RiskLevel =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: MEDIUM
    }
}

enum class FindingCategory {
    INCONSISTENCY,
    ILLEGAL,
    UNETHICAL,
    IRREGULARITY;

    companion object {
        fun fromString(value: String?): FindingCategory =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: IRREGULARITY
    }
}

enum class FindingSeverity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    companion object {
        fun fromString(value: String?): FindingSeverity =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: MEDIUM
    }
}

enum class AnalysisScope {
    FULL_VIDEO_MULTIMODAL,
    METADATA_AND_TRANSCRIPT;

    companion object {
        fun fromString(value: String?): AnalysisScope =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
                ?: FULL_VIDEO_MULTIMODAL
    }
}

data class CategoryScores(
    val inconsistency: Int,
    val illegality: Int,
    val unethical: Int,
    val irregularity: Int
)

data class AuditFinding(
    val category: FindingCategory,
    val severity: FindingSeverity,
    val timestamp: String,
    val title: String,
    val description: String,
    val evidenceQuote: String,
    val recommendation: String
)

data class VideoMetadata(
    val videoId: String,
    val canonicalUrl: String,
    val originalUrl: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String,
    val descriptionSnippet: String = "",
    val transcriptSnippet: String = ""
)

data class VideoAuditReport(
    val id: String = "",
    val userId: String = "",
    val videoId: String,
    val videoUrl: String,
    val videoTitle: String,
    val channelName: String,
    val thumbnailUrl: String,
    val analyzedAtMillis: Long,
    val language: AppLanguage,
    val analysisScope: AnalysisScope,
    val overallRiskScore: Int,
    val riskLevel: RiskLevel,
    val verdictHeadline: String,
    val executiveSummary: String,
    val categoryScores: CategoryScores,
    val findings: List<AuditFinding>,
    val positiveSignals: List<String>
)

data class FollowUpMessage(
    val id: String,
    val isUser: Boolean,
    val text: String
)
