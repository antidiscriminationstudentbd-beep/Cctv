package com.example.ui

import com.example.model.AnalysisScope
import com.example.model.AppLanguage
import com.example.model.AuditFocus
import com.example.model.FindingCategory
import com.example.model.FindingSeverity
import com.example.model.RiskLevel

data class AppStrings(
    val appTitle: String,
    val appSubtitle: String,
    val navInspect: String,
    val navHistory: String,
    val heroBadge: String,
    val heroTitle: String,
    val heroDesc: String,
    val urlFieldLabel: String,
    val urlFieldPlaceholder: String,
    val pasteButton: String,
    val sampleLinkLabel: String,
    val focusLabel: String,
    val analyzeButton: String,
    val analyzingButton: String,
    val fetchingMetadata: String,
    val invalidUrlError: String,
    val clipboardEmptyError: String,
    val recentAuditsTitle: String,
    val viewAll: String,
    val emptyHistoryTitle: String,
    val emptyHistorySubtitle: String,
    val clearHistory: String,
    val reportTitle: String,
    val riskScoreLabel: String,
    val executiveSummaryTitle: String,
    val pillarBreakdownTitle: String,
    val findingsTitle: String,
    val noFindingsTitle: String,
    val noFindingsDesc: String,
    val positiveSignalsTitle: String,
    val evidenceLabel: String,
    val recommendationLabel: String,
    val scopeFullVideo: String,
    val scopeMetadataOnly: String,
    val followUpTitle: String,
    val followUpHint: String,
    val sendQuestion: String,
    val openInYoutube: String,
    val shareReport: String,
    val retryButton: String,
    val searchHistoryPlaceholder: String,
    val filterAll: String,
    val filterFlagged: String,
    val filterSafe: String,
    val issuesCountFormat: String
) {
    fun focusLabel(focus: AuditFocus): String = when (focus) {
        AuditFocus.ALL -> if (isBn) "সবগুলো" else "All Pillars"
        AuditFocus.INCONSISTENCY -> if (isBn) "অসঙ্গতি" else "Inconsistency"
        AuditFocus.ILLEGAL -> if (isBn) "অবৈধতা" else "Illegal"
        AuditFocus.UNETHICAL -> if (isBn) "অনৈতিকতা" else "Unethical"
        AuditFocus.IRREGULARITY -> if (isBn) "অনিয়ম" else "Irregularity"
    }

    fun categoryLabel(category: FindingCategory): String = when (category) {
        FindingCategory.INCONSISTENCY -> if (isBn) "অসঙ্গতি" else "Inconsistency"
        FindingCategory.ILLEGAL -> if (isBn) "অবৈধ" else "Illegal"
        FindingCategory.UNETHICAL -> if (isBn) "অনৈতিক" else "Unethical"
        FindingCategory.IRREGULARITY -> if (isBn) "অনিয়ম" else "Irregularity"
    }

    fun severityLabel(severity: FindingSeverity): String = when (severity) {
        FindingSeverity.LOW -> if (isBn) "কম" else "Low"
        FindingSeverity.MEDIUM -> if (isBn) "মাঝারি" else "Medium"
        FindingSeverity.HIGH -> if (isBn) "উচ্চ" else "High"
        FindingSeverity.CRITICAL -> if (isBn) "গুরুতর" else "Critical"
    }

    fun riskLabel(level: RiskLevel): String = when (level) {
        RiskLevel.SAFE -> if (isBn) "নিরাপদ" else "Safe"
        RiskLevel.LOW -> if (isBn) "স্বল্প ঝুঁকি" else "Low Risk"
        RiskLevel.MEDIUM -> if (isBn) "সতর্কতা" else "Moderate"
        RiskLevel.HIGH -> if (isBn) "উচ্চ ঝুঁকি" else "High Risk"
        RiskLevel.CRITICAL -> if (isBn) "অতি ঝুঁকিপূর্ণ" else "Critical"
    }

    fun scopeLabel(scope: AnalysisScope): String = when (scope) {
        AnalysisScope.FULL_VIDEO_MULTIMODAL -> scopeFullVideo
        AnalysisScope.METADATA_AND_TRANSCRIPT -> scopeMetadataOnly
    }

    private val isBn: Boolean
        get() = appSubtitle.contains("ভিডিও")
}

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.BENGALI -> AppStrings(
        appTitle = "ClipAudit",
        appSubtitle = "YouTube ভিডিও অসঙ্গতি ও নৈতিকতা পরীক্ষক",
        navInspect = "পরীক্ষা",
        navHistory = "ইতিহাস",
        heroBadge = "AI ফরেনসিক অডিট",
        heroTitle = "যেকোনো YouTube লিংক যাচাই করুন",
        heroDesc = "ভিডিওতে থাকা অসঙ্গতি, অবৈধ কার্যক্রম, অনৈতিক বক্তব্য বা নিয়মভঙ্গ মুহূর্তেই শনাক্ত করুন।",
        urlFieldLabel = "YouTube ভিডিও লিংক",
        urlFieldPlaceholder = "https://youtu.be/... অথবা youtube.com/watch?v=...",
        pasteButton = "পেস্ট",
        sampleLinkLabel = "নমুনা লিংক: youtu.be/GGcpKEBnGFY",
        focusLabel = "বিশ্লেষণের অগ্রাধিকার",
        analyzeButton = "ভিডিও বিশ্লেষণ করুন",
        analyzingButton = "বিশ্লেষণ চলছে...",
        fetchingMetadata = "YouTube ভিডিওর তথ্য সংগ্রহ করা হচ্ছে...",
        invalidUrlError = "অনুগ্রহ করে একটি বৈধ YouTube ভিডিও লিংক দিন।",
        clipboardEmptyError = "ক্লিপবোর্ডে কোনো লেখা পাওয়া যায়নি।",
        recentAuditsTitle = "সাম্প্রতিক যাচাইকৃত ভিডিও",
        viewAll = "সব দেখুন",
        emptyHistoryTitle = "এখনো কোনো ভিডিও পরীক্ষা করা হয়নি",
        emptyHistorySubtitle = "উপরে একটি YouTube লিংক পেস্ট করুন অথবা YouTube অ্যাপ থেকে সরাসরি শেয়ার করুন।",
        clearHistory = "সব মুছুন",
        reportTitle = "ভিডিও অডিট রিপোর্ট",
        riskScoreLabel = "ঝুঁকি স্কোর",
        executiveSummaryTitle = "সারসংক্ষেপ",
        pillarBreakdownTitle = "৪টি মানদণ্ডে বিশ্লেষণ",
        findingsTitle = "শনাক্তকৃত অসঙ্গতি ও অনিয়ম",
        noFindingsTitle = "কোনো গুরুতর অসঙ্গতি পাওয়া যায়নি",
        noFindingsDesc = "এই ভিডিওতে উল্লেখযোগ্য অবৈধ, অনৈতিক বা নিয়মভঙ্গকারী উপাদান পরিলক্ষিত হয়নি।",
        positiveSignalsTitle = "ইতিবাচক ও নিরাপদ দিকসমূহ",
        evidenceLabel = "পর্যবেক্ষণ / প্রমাণ",
        recommendationLabel = "করণীয় / পরামর্শ",
        scopeFullVideo = "পূর্ণ ভিডিও (দৃশ্য ও অডিও) বিশ্লেষণ",
        scopeMetadataOnly = "মেটাডাটা ও ক্যাপশন ভিত্তিক বিশ্লেষণ",
        followUpTitle = "ভিডিও সম্পর্কে প্রশ্ন করুন",
        followUpHint = "যেমন: কোন অংশে অসঙ্গতি আছে বা এটি কি নিরাপদ?",
        sendQuestion = "জিজ্ঞাসা করুন",
        openInYoutube = "YouTube-এ দেখুন",
        shareReport = "রিপোর্ট শেয়ার করুন",
        retryButton = "আবার চেষ্টা করুন",
        searchHistoryPlaceholder = "শিরোনাম বা চ্যানেল খুঁজুন...",
        filterAll = "সব",
        filterFlagged = "সমস্যাযুক্ত",
        filterSafe = "নিরাপদ",
        issuesCountFormat = "%dটি পর্যবেক্ষণ"
    )

    AppLanguage.ENGLISH -> AppStrings(
        appTitle = "ClipAudit",
        appSubtitle = "YouTube Video Integrity & Ethics Inspector",
        navInspect = "Inspect",
        navHistory = "History",
        heroBadge = "AI FORENSIC AUDIT",
        heroTitle = "Audit Any YouTube Video Link",
        heroDesc = "Detect factual inconsistencies, illegal content, unethical conduct, and policy irregularities with timestamps.",
        urlFieldLabel = "YouTube Video Link",
        urlFieldPlaceholder = "https://youtu.be/... or youtube.com/watch?v=...",
        pasteButton = "Paste",
        sampleLinkLabel = "Sample: youtu.be/GGcpKEBnGFY",
        focusLabel = "Audit Focus",
        analyzeButton = "Analyze Video",
        analyzingButton = "Analyzing...",
        fetchingMetadata = "Fetching YouTube video metadata...",
        invalidUrlError = "Please enter a valid YouTube video URL.",
        clipboardEmptyError = "Clipboard is empty.",
        recentAuditsTitle = "Recent Audits",
        viewAll = "View all",
        emptyHistoryTitle = "No videos audited yet",
        emptyHistorySubtitle = "Paste a YouTube link above or share directly from the YouTube app.",
        clearHistory = "Clear All",
        reportTitle = "Video Audit Report",
        riskScoreLabel = "Risk Score",
        executiveSummaryTitle = "Executive Summary",
        pillarBreakdownTitle = "4-Pillar Breakdown",
        findingsTitle = "Detected Issues & Irregularities",
        noFindingsTitle = "No Major Violations Detected",
        noFindingsDesc = "No significant illegal, unethical, or irregular content was found in this video.",
        positiveSignalsTitle = "Compliant & Positive Signals",
        evidenceLabel = "Evidence / Cue",
        recommendationLabel = "Recommendation",
        scopeFullVideo = "Full Video (Visual & Audio) Audit",
        scopeMetadataOnly = "Metadata & Transcript Audit",
        followUpTitle = "Ask About This Video",
        followUpHint = "e.g., What specific claim was misleading?",
        sendQuestion = "Ask",
        openInYoutube = "Open in YouTube",
        shareReport = "Share Report",
        retryButton = "Try Again",
        searchHistoryPlaceholder = "Search title or channel...",
        filterAll = "All",
        filterFlagged = "Flagged",
        filterSafe = "Safe",
        issuesCountFormat = "%d findings"
    )
}
