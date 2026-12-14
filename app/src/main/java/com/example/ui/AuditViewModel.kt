package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.YouTubeMetadataFetcher
import com.example.data.YouTubeUrlParser
import com.example.data.ai.VideoAuditAiService
import com.example.data.local.PreferencesManager
import com.example.data.remote.FirestoreAuditRepository
import com.example.model.AppLanguage
import com.example.model.AuditFocus
import com.example.model.FollowUpMessage
import com.example.model.RiskLevel
import com.example.model.VideoAuditReport
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AuditViewModel"
private const val STOP_TIMEOUT_MILLIS = 5_000L

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data class Loading(
        val stepMessage: String,
        val videoTitle: String? = null,
        val thumbnailUrl: String? = null
    ) : AnalysisUiState

    data class Success(val reportId: String) : AnalysisUiState
    data class Error(val message: String) : AnalysisUiState
}

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Success(val items: List<VideoAuditReport>) : HistoryUiState
    data class Error(val message: String) : HistoryUiState
}

enum class HistoryFilter {
    ALL, FLAGGED, SAFE
}

data class InspectorUiState(
    val urlInput: String = "",
    val selectedFocus: AuditFocus = AuditFocus.ALL,
    val language: AppLanguage = AppLanguage.BENGALI,
    val analysisState: AnalysisUiState = AnalysisUiState.Idle,
    val historySearchQuery: String = "",
    val historyFilter: HistoryFilter = HistoryFilter.ALL
)

data class FollowUpState(
    val messages: List<FollowUpMessage> = emptyList(),
    val isSending: Boolean = false,
    val errorMessage: String? = null
)

class AuditViewModel(
    private val repository: FirestoreAuditRepository,
    private val preferencesManager: PreferencesManager,
    private val currentUserId: String,
    private val userDisplayName: String
) : ViewModel() {

    private val metadataFetcher = YouTubeMetadataFetcher()
    private val aiService = VideoAuditAiService()

    private val _uiState = MutableStateFlow(InspectorUiState())
    val uiState: StateFlow<InspectorUiState> = _uiState.asStateFlow()

    val historyState: StateFlow<HistoryUiState> = repository.observeAuditHistory(currentUserId)
        .map<List<VideoAuditReport>, HistoryUiState> { HistoryUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing audit history", rootError)
            emit(HistoryUiState.Error(rootError.message ?: "Failed to load audit history"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = HistoryUiState.Loading
        )

    private val _followUpByReportId = MutableStateFlow<Map<String, FollowUpState>>(emptyMap())
    val followUpByReportId: StateFlow<Map<String, FollowUpState>> = _followUpByReportId.asStateFlow()

    init {
        viewModelScope.launch {
            val localLang = preferencesManager.languageFlow.first()
            _uiState.update { it.copy(language = localLang) }
            repository.ensureUserProfile(
                userId = currentUserId,
                displayName = userDisplayName,
                preferredLanguage = localLang
            ).onSuccess { remoteLang ->
                if (remoteLang != localLang) {
                    preferencesManager.setLanguage(remoteLang)
                }
            }
        }
        viewModelScope.launch {
            preferencesManager.languageFlow.collect { lang ->
                _uiState.update { it.copy(language = lang) }
            }
        }
    }

    fun onUrlInputChange(newValue: String) {
        _uiState.update {
            it.copy(
                urlInput = newValue,
                analysisState = if (it.analysisState is AnalysisUiState.Error) {
                    AnalysisUiState.Idle
                } else {
                    it.analysisState
                }
            )
        }
    }

    fun onIncomingSharedText(sharedText: String?) {
        val extracted = YouTubeUrlParser.extractFirstUrl(sharedText) ?: return
        _uiState.update {
            it.copy(urlInput = extracted, analysisState = AnalysisUiState.Idle)
        }
    }

    fun applySampleLink() {
        _uiState.update {
            it.copy(
                urlInput = "https://youtu.be/GGcpKEBnGFY?si=9nURN3dbWsyq8olD",
                analysisState = AnalysisUiState.Idle
            )
        }
    }

    fun onFocusSelected(focus: AuditFocus) {
        _uiState.update { it.copy(selectedFocus = focus) }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.language == AppLanguage.BENGALI) {
            AppLanguage.ENGLISH
        } else {
            AppLanguage.BENGALI
        }
        viewModelScope.launch {
            preferencesManager.setLanguage(next)
            repository.updatePreferredLanguage(currentUserId, next)
        }
    }

    fun onHistorySearchChange(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
    }

    fun onHistoryFilterChange(filter: HistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun consumeNavigationSuccess() {
        _uiState.update {
            if (it.analysisState is AnalysisUiState.Success) {
                it.copy(analysisState = AnalysisUiState.Idle)
            } else {
                it
            }
        }
    }

    fun analyzeCurrentUrl() {
        val currentState = _uiState.value
        val strings = stringsFor(currentState.language)
        val parsed = YouTubeUrlParser.parse(currentState.urlInput)
        if (parsed == null) {
            _uiState.update {
                it.copy(analysisState = AnalysisUiState.Error(strings.invalidUrlError))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    analysisState = AnalysisUiState.Loading(
                        stepMessage = strings.fetchingMetadata,
                        thumbnailUrl = parsed.thumbnailUrl
                    )
                )
            }
            try {
                val metadata = metadataFetcher.fetchMetadata(parsed)
                _uiState.update {
                    it.copy(
                        analysisState = AnalysisUiState.Loading(
                            stepMessage = strings.analyzingButton,
                            videoTitle = metadata.title,
                            thumbnailUrl = metadata.thumbnailUrl
                        )
                    )
                }

                val report = aiService.analyzeVideo(
                    metadata = metadata,
                    language = currentState.language,
                    focus = currentState.selectedFocus
                ) { progressText ->
                    _uiState.update {
                        it.copy(
                            analysisState = AnalysisUiState.Loading(
                                stepMessage = progressText,
                                videoTitle = metadata.title,
                                thumbnailUrl = metadata.thumbnailUrl
                            )
                        )
                    }
                }

                val saveResult = repository.saveReport(
                    userId = currentUserId,
                    report = report.copy(userId = currentUserId)
                )
                saveResult.fold(
                    onSuccess = { docId ->
                        _uiState.update {
                            it.copy(analysisState = AnalysisUiState.Success(docId))
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                analysisState = AnalysisUiState.Error(
                                    error.localizedMessage ?: "Failed to save audit report."
                                )
                            )
                        }
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Video audit timed out", e)
                val msg = if (currentState.language == AppLanguage.BENGALI) {
                    "বিশ্লেষণে সময় বেশি লাগছে (টাইমআউট)। অনুগ্রহ করে আবার চেষ্টা করুন।"
                } else {
                    "Analysis timed out. Please try again."
                }
                _uiState.update { it.copy(analysisState = AnalysisUiState.Error(msg)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video audit failed", e)
                val errorText = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: if (currentState.language == AppLanguage.BENGALI) {
                        "ভিডিও বিশ্লেষণ ব্যর্থ হয়েছে।"
                    } else {
                        "Video analysis failed."
                    }
                _uiState.update { it.copy(analysisState = AnalysisUiState.Error(errorText)) }
            }
        }
    }

    fun observeReport(reportId: String): Flow<VideoAuditReport?> =
        repository.observeReport(currentUserId, reportId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing report $reportId", firestoreError ?: error)
                emit(null)
            }

    fun deleteReport(reportId: String, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteReport(currentUserId, reportId).onFailure { e ->
                onError(e.localizedMessage ?: "Failed to delete report.")
            }
        }
    }

    fun clearHistory(onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.clearHistory(currentUserId).onFailure { e ->
                onError(e.localizedMessage ?: "Failed to clear history.")
            }
        }
    }

    fun askFollowUp(report: VideoAuditReport, question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank()) return

        val existing = _followUpByReportId.value[report.id] ?: FollowUpState()
        if (existing.isSending) return

        val userMsg = FollowUpMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = trimmed
        )

        val updatedBeforeSend = existing.copy(
            messages = existing.messages + userMsg,
            isSending = true,
            errorMessage = null
        )
        _followUpByReportId.update { it + (report.id to updatedBeforeSend) }

        viewModelScope.launch {
            try {
                val replyBuffer = StringBuilder()
                aiService.streamFollowUp(
                    report = report,
                    history = existing.messages,
                    question = trimmed
                ).collect { chunk ->
                    replyBuffer.append(chunk)
                }
                val replyText = replyBuffer.toString().trim()
                if (replyText.isBlank()) {
                    throw IllegalStateException("Empty reply received from AI.")
                }
                val aiMsg = FollowUpMessage(
                    id = "m_${System.currentTimeMillis()}",
                    isUser = false,
                    text = replyText
                )
                _followUpByReportId.update { map ->
                    val current = map[report.id] ?: updatedBeforeSend
                    map + (report.id to current.copy(
                        messages = current.messages + aiMsg,
                        isSending = false
                    ))
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Follow-up timed out", e)
                val err = if (report.language == AppLanguage.BENGALI) {
                    "উত্তর পেতে সময় বেশি লাগছে। আবার চেষ্টা করুন।"
                } else {
                    "Follow-up timed out. Please try again."
                }
                _followUpByReportId.update { map ->
                    val current = map[report.id] ?: updatedBeforeSend
                    map + (report.id to current.copy(isSending = false, errorMessage = err))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up failed", e)
                _followUpByReportId.update { map ->
                    val current = map[report.id] ?: updatedBeforeSend
                    map + (report.id to current.copy(
                        isSending = false,
                        errorMessage = e.localizedMessage ?: "Failed to answer question."
                    ))
                }
            }
        }
    }

    fun filterHistory(
        items: List<VideoAuditReport>,
        query: String,
        filter: HistoryFilter
    ): List<VideoAuditReport> {
        return items.filter { report ->
            val matchesQuery = query.isBlank() ||
                report.videoTitle.contains(query, ignoreCase = true) ||
                report.channelName.contains(query, ignoreCase = true) ||
                report.verdictHeadline.contains(query, ignoreCase = true)

            val matchesFilter = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.FLAGGED -> report.riskLevel in setOf(
                    RiskLevel.MEDIUM, RiskLevel.HIGH, RiskLevel.CRITICAL
                ) || report.findings.isNotEmpty()
                HistoryFilter.SAFE -> report.riskLevel in setOf(
                    RiskLevel.SAFE, RiskLevel.LOW
                ) && report.findings.isEmpty()
            }
            matchesQuery && matchesFilter
        }
    }
}
