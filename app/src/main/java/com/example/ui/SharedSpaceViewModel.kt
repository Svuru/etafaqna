package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAnalysisUiState
import com.example.ai.ContractAiAnalyzer
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.DocumentAnnotationType
import com.example.data.DocumentCategory
import com.example.data.DocumentTagHelper
import com.example.data.EncryptedPdfSyncManager
import com.example.data.ExpiryReminderRepository
import com.example.data.PaymentMemo
import com.example.data.SharedSpace
import com.example.data.SpaceActivityEventType
import com.example.data.SpaceActivityLog
import com.example.data.SpaceDocument
import com.example.data.SpaceDocumentAnnotation
import com.example.data.SpacePaymentReminder
import com.example.data.local.OfflineCacheRepository
import com.example.notifications.ExpiryReminderScheduler
import com.example.notifications.ReminderHelper
import com.example.util.AgreementFormatters
import com.example.util.CryptoAndPdfUtils
import com.example.util.DocumentOcrHelper
import com.example.util.ExtractedExpiryDateCandidate
import com.example.util.NetworkMonitor
import com.example.util.ProcessedAttachment
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SharedSpaceUiState(
    val isLoading: Boolean = true,
    val isOfflineMode: Boolean = false,
    val space: SharedSpace? = null,
    val documents: List<SpaceDocument> = emptyList(),
    val docSearchQuery: String = "",
    val selectedDocCategory: DocumentCategory? = null,
    val selectedDocTag: String? = null,
    val docCategoryCounts: Map<DocumentCategory, Int> = emptyMap(),
    val availableDocTags: List<String> = emptyList(),
    val filteredDocuments: List<SpaceDocument> = emptyList(),
    val docMatchedOcrSnippets: Map<String, String> = emptyMap(),
    val docExpiryCandidates: Map<String, List<ExtractedExpiryDateCandidate>> = emptyMap(),
    val expiryReminders: List<ContractExpiryReminder> = emptyList(),
    val paymentMemos: List<PaymentMemo> = emptyList(),
    val paymentReminders: List<SpacePaymentReminder> = emptyList(),
    val activityLogs: List<SpaceActivityLog> = emptyList(),
    val documentAnnotations: List<SpaceDocumentAnnotation> = emptyList(),
    val selectedDocAiState: AiAnalysisUiState = AiAnalysisUiState.Idle,
    val isBusy: Boolean = false,
    val snackbarMessage: String? = null
)

class SharedSpaceViewModel(
    private val spaceId: String,
    private val currentUserId: String,
    private val repository: ContractRepository,
    private val offlineCache: OfflineCacheRepository? = null,
    private val aiAnalyzer: ContractAiAnalyzer? = null,
    private val networkMonitor: NetworkMonitor? = null,
    private val encryptedPdfSyncManager: EncryptedPdfSyncManager? = null,
    private val expiryReminderRepository: ExpiryReminderRepository? = null
) : ViewModel() {

    private val docSearchQuery = MutableStateFlow("")
    private val selectedDocCategory = MutableStateFlow<DocumentCategory?>(null)
    private val selectedDocTag = MutableStateFlow<String?>(null)
    private val selectedDocForAi = MutableStateFlow<String?>(null)
    private val transientDocAiStates = MutableStateFlow<Map<String, AiAnalysisUiState>>(emptyMap())
    private val isBusy = MutableStateFlow(false)
    private val snackbarMessage = MutableStateFlow<String?>(null)
    private var hasLoggedSpaceView = false
    private val loggedViewedDocIds = mutableSetOf<String>()
    private val backfilledDocIds = mutableSetOf<String>()

    private val spaceFlow = repository.observeSpace(spaceId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(null)
        }

    private val documentsFlow = repository.observeSpaceDocuments(spaceId, currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }

    private val memosFlow = repository.observeSpacePaymentMemos(spaceId, currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }

    private val remindersFlow = repository.observeSpacePaymentReminders(spaceId, currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }

    private val activityLogsFlow = repository.observeSpaceActivityLogs(spaceId, currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }

    private val annotationsFlow = repository.observeSpaceDocumentAnnotations(spaceId, currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptyList())
        }

    private val isOnlineFlow: StateFlow<Boolean> = (networkMonitor?.isOnline ?: flowOf(true))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), networkMonitor?.isCurrentlyOnline() ?: true)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val selectedDocCachedAiFlow = selectedDocForAi
        .flatMapLatest { docId ->
            if (docId.isNullOrBlank() || offlineCache == null) {
                flowOf(null)
            } else {
                offlineCache.observeAiAnalysis("space_doc_$docId").catch { emit(null) }
            }
        }

    private val selectedDocAiStateFlow = combine(
        selectedDocForAi,
        transientDocAiStates,
        selectedDocCachedAiFlow
    ) { docId, transientMap, cached ->
        if (docId.isNullOrBlank()) {
            AiAnalysisUiState.Idle
        } else {
            when (val t = transientMap[docId] ?: AiAnalysisUiState.Idle) {
                is AiAnalysisUiState.Loading,
                is AiAnalysisUiState.Error -> t
                is AiAnalysisUiState.Success -> cached?.let { AiAnalysisUiState.Success(it) } ?: t
                AiAnalysisUiState.Idle -> cached?.let { AiAnalysisUiState.Success(it) } ?: AiAnalysisUiState.Idle
            }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.Default) {
            documentsFlow.collect { docs ->
                docs.forEach { doc ->
                    if (doc.extractedText.isNullOrBlank() &&
                        !doc.previewBase64.isNullOrBlank() &&
                        backfilledDocIds.add(doc.id)
                    ) {
                        val extracted = DocumentOcrHelper.extractTextFromPreviewBase64(doc.previewBase64)
                        if (!extracted.isNullOrBlank()) {
                            repository.updateCachedSpaceDocOcr(doc.id, extracted)
                        }
                    }
                }
            }
        }
    }

    private data class SpaceCoreLists(
        val space: SharedSpace?,
        val docs: List<SpaceDocument>,
        val memos: List<PaymentMemo>,
        val reminders: List<SpacePaymentReminder>
    )

    private val coreListsFlow = combine(
        spaceFlow,
        documentsFlow,
        memosFlow,
        remindersFlow
    ) { s, d, m, r ->
        SpaceCoreLists(s, d, m, r)
    }

    private val expiryRemindersFlow: StateFlow<List<ContractExpiryReminder>> =
        (expiryReminderRepository?.reminders ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private data class SpaceMetaState(
        val searchQuery: String,
        val selectedCategory: DocumentCategory?,
        val selectedTag: String?,
        val isOnline: Boolean,
        val selectedDocAiState: AiAnalysisUiState,
        val isBusy: Boolean,
        val snackbarMessage: String?,
        val expiryReminders: List<ContractExpiryReminder>
    )

    private val docFilterCriteriaFlow = combine(
        docSearchQuery,
        selectedDocCategory,
        selectedDocTag
    ) { q, cat, tag ->
        Triple(q, cat, tag)
    }

    private val metaStateFlow = combine(
        combine(docFilterCriteriaFlow, isOnlineFlow, selectedDocAiStateFlow) { filterTuple, online, docAi ->
            Triple(filterTuple, online, docAi)
        },
        combine(isBusy, snackbarMessage, expiryRemindersFlow) { busy, msg, rems ->
            Triple(busy, msg, rems)
        }
    ) { first, second ->
        SpaceMetaState(
            searchQuery = first.first.first,
            selectedCategory = first.first.second,
            selectedTag = first.first.third,
            isOnline = first.second,
            selectedDocAiState = first.third,
            isBusy = second.first,
            snackbarMessage = second.second,
            expiryReminders = second.third
        )
    }

    val uiState: StateFlow<SharedSpaceUiState> = combine(
        coreListsFlow,
        activityLogsFlow,
        annotationsFlow,
        metaStateFlow
    ) { core, logs, annotations, meta ->
        val rawQ = meta.searchQuery.trim()
        val normQ = rawQ.lowercase()
        val activeCat = meta.selectedCategory
        val activeTag = meta.selectedTag?.trim()?.takeIf { it.isNotBlank() }
        val snippets = mutableMapOf<String, String>()
        val docExpiryMap = core.docs.associate { doc ->
            doc.id to DocumentOcrHelper.extractExpiryDatesFromText(doc.extractedText)
        }.filterValues { it.isNotEmpty() }

        val docCategoryCounts = DocumentCategory.entries.associateWith { cat ->
            core.docs.count { it.categoryEnum == cat }
        }
        val availableDocTags = core.docs
            .flatMap { it.tags }
            .map { DocumentTagHelper.normalizeTag(it) }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(16)

        val filteredDocs = core.docs.filter { doc ->
            val matchesCategory = activeCat == null || doc.categoryEnum == activeCat
            val matchesTag = activeTag == null || doc.tags.any { it.equals(activeTag, ignoreCase = true) }
            val matchesSearch = if (normQ.isEmpty()) {
                true
            } else {
                val metaMatch = (
                    listOf(
                        doc.title,
                        doc.fileName,
                        doc.uploadedByName,
                        doc.sha256Hash,
                        doc.categoryEnum.displayLabel,
                        doc.categoryEnum.shortLabel
                    ) + doc.tags
                    ).joinToString(" ").lowercase().contains(normQ)
                val ocrMatch = doc.extractedText?.lowercase()?.contains(normQ) == true
                if (ocrMatch) {
                    DocumentOcrHelper.buildSearchSnippet(doc.extractedText, rawQ)?.let { snippet ->
                        snippets[doc.id] = snippet
                    }
                }
                metaMatch || ocrMatch
            }
            matchesCategory && matchesTag && matchesSearch
        }

        SharedSpaceUiState(
            isLoading = false,
            isOfflineMode = !meta.isOnline,
            space = core.space,
            documents = core.docs,
            docSearchQuery = meta.searchQuery,
            selectedDocCategory = activeCat,
            selectedDocTag = activeTag,
            docCategoryCounts = docCategoryCounts,
            availableDocTags = availableDocTags,
            filteredDocuments = filteredDocs,
            docMatchedOcrSnippets = snippets,
            docExpiryCandidates = docExpiryMap,
            expiryReminders = meta.expiryReminders.filter { it.spaceId == spaceId },
            paymentMemos = core.memos,
            paymentReminders = core.reminders,
            activityLogs = logs,
            documentAnnotations = annotations,
            selectedDocAiState = meta.selectedDocAiState,
            isBusy = meta.isBusy,
            snackbarMessage = meta.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SharedSpaceUiState()
    )

    fun onDocSearchQueryChange(query: String) {
        docSearchQuery.value = query
    }

    fun onDocCategorySelected(category: DocumentCategory?) {
        selectedDocCategory.value = category
    }

    fun onDocTagSelected(tag: String?) {
        selectedDocTag.value = tag?.let { DocumentTagHelper.normalizeTag(it) }?.takeIf { it.isNotBlank() }
    }

    fun clearDocCategoryFilters() {
        selectedDocCategory.value = null
        selectedDocTag.value = null
    }

    fun updateDocumentCategorization(
        doc: SpaceDocument,
        category: DocumentCategory,
        tags: List<String>
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.updateSpaceDocumentCategorization(space, doc, category, tags)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تحديث تصنيف المستند إلى ${category.displayLabel} ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث تصنيف المستند."
            }
        }
    }

    fun selectDocumentForAi(docId: String?) {
        selectedDocForAi.value = docId
    }

    fun analyzeSpaceDocumentWithAi(doc: SpaceDocument) {
        val analyzer = aiAnalyzer ?: run {
            transientDocAiStates.update { it + (doc.id to AiAnalysisUiState.Error("محرك الذكاء الاصطناعي غير مهيأ.")) }
            return
        }
        selectedDocForAi.value = doc.id
        if (uiState.value.isOfflineMode) {
            transientDocAiStates.update {
                it + (doc.id to AiAnalysisUiState.Error("يتطلب التحليل الجديد اتصالًا بالإنترنت."))
            }
            return
        }
        transientDocAiStates.update { it + (doc.id to AiAnalysisUiState.Loading) }
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                CryptoAndPdfUtils.decodePreviewBitmap(doc.previewBase64)
            }
            val ocrText = doc.extractedText?.takeIf { it.isNotBlank() }
                ?: DocumentOcrHelper.extractTextFromPreviewBase64(doc.previewBase64)?.also {
                    repository.updateCachedSpaceDocOcr(doc.id, it)
                }
            val docNotes = uiState.value.documentAnnotations
                .filter { it.documentId == doc.id && it.text.isNotBlank() }
                .joinToString("\n") { "${it.annotationTypeEnum.displayLabel} (${it.authorName}): ${it.text}" }
            val meta = "اسم الملف: ${doc.fileName} | رافع المستند: ${doc.uploadedByName} | النوع: ${doc.mimeType}"

            val res = analyzer.analyzeAgreementOrDocument(
                title = doc.title.ifBlank { doc.fileName },
                bodyText = docNotes,
                ocrTexts = listOfNotNull(ocrText),
                metadataSummary = meta,
                previewBitmap = bitmap,
                sourceHash = doc.sha256Hash
            )
            res.onSuccess { summary ->
                offlineCache?.saveAiAnalysis(
                    targetKey = "space_doc_${doc.id}",
                    targetId = doc.id,
                    targetType = "SPACE_DOC",
                    result = summary
                )
                transientDocAiStates.update { it + (doc.id to AiAnalysisUiState.Success(summary)) }
                snackbarMessage.value = "تم تلخيص المستند واستخراج التواريخ والالتزامات ✓"
            }.onFailure { err ->
                transientDocAiStates.update {
                    it + (doc.id to AiAnalysisUiState.Error(err.localizedMessage ?: "تعذر تحليل المستند."))
                }
            }
        }
    }

    fun toggleDocObligationCompleted(docId: String, obligationId: String) {
        viewModelScope.launch {
            offlineCache?.toggleObligationCompleted("space_doc_$docId", obligationId)
        }
    }

    fun recordSpaceViewedIfNeeded(space: SharedSpace?) {
        if (space == null || hasLoggedSpaceView || space.memberUids.size != 2) return
        hasLoggedSpaceView = true
        viewModelScope.launch {
            repository.recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.SPACE_VIEWED,
                summary = "قام بمعاينة المساحة المشتركة «${space.title}»",
                targetId = space.id,
                targetTitle = space.title
            )
        }
    }

    fun recordDocumentViewed(doc: SpaceDocument) {
        val space = uiState.value.space ?: return
        if (!loggedViewedDocIds.add(doc.id)) return
        val docLabel = doc.title.ifBlank { doc.fileName }
        viewModelScope.launch {
            repository.recordSpaceActivity(
                spaceId = space.id,
                memberUids = space.memberUids,
                eventType = SpaceActivityEventType.DOCUMENT_VIEWED,
                summary = "شاهد المستند: $docLabel",
                targetId = doc.id,
                targetTitle = docLabel
            )
        }
    }

    fun addDocumentImage(
        context: Context,
        uri: Uri,
        title: String,
        defaultName: String = "space_doc.jpg",
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val processed = withContext(Dispatchers.IO) {
                CryptoAndPdfUtils.processImageUri(context, uri, defaultName)
            }
            if (processed == null) {
                isBusy.value = false
                snackbarMessage.value = "تعذر قراءة الصورة المختارة."
                return@launch
            }
            val ocrText = DocumentOcrHelper.extractTextFromImageUri(context, uri)
                ?: DocumentOcrHelper.extractTextFromPreviewBase64(processed.previewBase64)
            val res = repository.addSpaceDocument(
                space = space,
                title = title,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64,
                extractedText = ocrText,
                category = category,
                tags = tags
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                if (!ocrText.isNullOrBlank()) {
                    "تم حفظ المستند وفهرسة النص للبحث الشامل ✓"
                } else {
                    "تم حفظ المستند وبصمته الرقمية في المساحة المشتركة."
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المستند."
            }
        }
    }

    fun addScannedDocument(
        title: String,
        processed: ProcessedAttachment,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val ocrText = processed.extractedText?.takeIf { it.isNotBlank() }
                ?: DocumentOcrHelper.extractTextFromPreviewBase64(processed.previewBase64)
            val res = repository.addSpaceDocument(
                space = space,
                title = title,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64,
                extractedText = ocrText,
                category = category,
                tags = tags
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                if (!ocrText.isNullOrBlank()) {
                    "تم قص وتحسين وفهرسة المستند في المساحة المشتركة ✓"
                } else {
                    "تم قص وتحسين وحفظ المستند في المساحة المشتركة ✓"
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المستند الممسوح."
            }
        }
    }

    fun addDocumentPdf(
        context: Context,
        uri: Uri,
        title: String,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val processed = withContext(Dispatchers.IO) {
                CryptoAndPdfUtils.processDocumentUri(context, uri)
            }
            if (processed == null) {
                isBusy.value = false
                snackbarMessage.value = "تعذر قراءة ملف PDF."
                return@launch
            }
            val ocrText = DocumentOcrHelper.extractTextFromPdfUri(context, uri)
            val res = repository.addSpaceDocument(
                space = space,
                title = title,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64,
                extractedText = ocrText,
                category = category,
                tags = tags
            )
            if (res.isSuccess) {
                encryptedPdfSyncManager?.onPdfUriReady(
                    context = context,
                    uri = uri,
                    fileName = processed.fileName,
                    scopeTag = "spaces",
                    parentId = space.id,
                    sha256Hash = processed.sha256Hash
                )
            }
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                if (!ocrText.isNullOrBlank()) {
                    "تمت أرشفة PDF وفهرسة نصه للبحث الشامل ✓"
                } else {
                    "تمت أرشفة ملف PDF في المساحة المشتركة."
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المستند."
            }
        }
    }

    fun addGeneratedPdfDocument(
        title: String,
        processed: ProcessedAttachment,
        pdfFile: File? = null,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.addSpaceDocument(
                space = space,
                title = title,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64,
                extractedText = processed.extractedText,
                category = category,
                tags = tags
            )
            if (res.isSuccess && pdfFile != null) {
                encryptedPdfSyncManager?.onPdfFileReady(
                    file = pdfFile,
                    fileName = processed.fileName,
                    scopeTag = "spaces",
                    parentId = space.id,
                    sha256Hash = processed.sha256Hash
                )
            }
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم دمج الصور الممسوحة وأرشفتها كملف PDF واحد في المساحة ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ ملف PDF."
            }
        }
    }

    fun exportScannedDocsAsPdf(
        context: Context,
        docs: List<SpaceDocument>,
        onReady: (File) -> Unit
    ) {
        val spaceTitle = uiState.value.space?.title?.takeIf { it.isNotBlank() } ?: "مستندات المساحة المشتركة"
        val imageBackedDocs = docs.filter { !it.previewBase64.isNullOrBlank() }
        if (imageBackedDocs.isEmpty()) {
            snackbarMessage.value = "لا توجد صور ممسوحة أو مستندات بصرية لتحويلها إلى PDF."
            return
        }
        isBusy.value = true
        viewModelScope.launch {
            val pdfFile = runCatching {
                withContext(Dispatchers.IO) {
                    CryptoAndPdfUtils.generateScannedPdfFromSpaceDocs(
                        context = context,
                        title = spaceTitle,
                        docs = imageBackedDocs
                    )
                }
            }.getOrNull()
            isBusy.value = false
            if (pdfFile != null) {
                encryptedPdfSyncManager?.onPdfFileReady(
                    file = pdfFile,
                    fileName = pdfFile.name,
                    scopeTag = "spaces_scans",
                    parentId = spaceId
                )
                onReady(pdfFile)
            } else {
                snackbarMessage.value = "تعذر تحويل الصور الممسوحة إلى ملف PDF واحد."
            }
        }
    }

    fun addDocumentAnnotation(
        document: SpaceDocument,
        type: DocumentAnnotationType,
        colorHex: String,
        xNorm: Double,
        yNorm: Double,
        widthNorm: Double? = null,
        heightNorm: Double? = null,
        text: String
    ) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.addSpaceDocumentAnnotation(
                space = space,
                document = document,
                type = type,
                colorHex = colorHex,
                xNorm = xNorm,
                yNorm = yNorm,
                widthNorm = widthNorm,
                heightNorm = heightNorm,
                text = text
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تمت إضافة ${type.displayLabel} وحفظها في سجل المساحة ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ الملاحظة أو الختم."
            }
        }
    }

    fun deleteDocumentAnnotation(annotation: SpaceDocumentAnnotation) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.deleteSpaceDocumentAnnotation(space, annotation)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم حذف الملاحظة."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حذف الملاحظة."
            }
        }
    }

    fun deleteDocument(doc: SpaceDocument) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.deleteSpaceDocument(space, doc)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم حذف المستند من المساحة."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حذف المستند."
            }
        }
    }

    fun createPaymentMemo(
        title: String,
        amountText: String,
        payerUid: String,
        payerName: String,
        dueDate: String?,
        note: String?,
        linkedContractId: String?,
        onCreated: () -> Unit
    ) {
        val space = uiState.value.space ?: return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            snackbarMessage.value = "اكتب عنوان مذكرة الدفع أولاً."
            return
        }
        val normalized = amountText
            .replace('٠', '0').replace('١', '1').replace('٢', '2')
            .replace('٣', '3').replace('٤', '4').replace('٥', '5')
            .replace('٦', '6').replace('٧', '7').replace('٨', '8')
            .replace('٩', '9').replace(',', '.')
        val amount = normalized.toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            snackbarMessage.value = "أدخل مبلغًا صحيحًا أكبر من صفر."
            return
        }
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.createPaymentMemo(
                space = space,
                title = cleanTitle,
                amount = amount,
                currency = "جنيه",
                payerUid = payerUid,
                payerName = payerName,
                dueDate = dueDate,
                note = note,
                linkedContractId = linkedContractId
            )
            isBusy.value = false
            if (res.isSuccess) {
                snackbarMessage.value = "تم تسجيل مذكرة الدفع في المساحة المشتركة."
                onCreated()
            } else {
                snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر إنشاء مذكرة الدفع."
            }
        }
    }

    fun markPaymentMemoPaid(memo: PaymentMemo) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.markPaymentMemoPaid(space, memo)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تأكيد سداد المذكرة بنجاح ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث حالة السداد."
            }
        }
    }

    fun deletePaymentMemo(memo: PaymentMemo) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.deletePaymentMemo(space, memo)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم حذف مذكرة الدفع."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حذف المذكرة."
            }
        }
    }

    fun sendReminderForContract(contract: ContractRecord) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val dueText = contract.dueDate?.takeIf { it.isNotBlank() }?.let {
                val (badge, _) = AgreementFormatters.formatDueBadge(it, false)
                "الاستحقاق: $badge ($it)"
            } ?: "تذكير بمتابعة السداد"
            val amountText = contract.amount?.let {
                " · ${AgreementFormatters.formatAmount(it)} ${contract.currency}"
            }.orEmpty()
            val res = repository.sendBilateralPaymentReminder(
                spaceId = space.id,
                memberUids = space.memberUids,
                contractId = contract.id,
                contractTitle = contract.title,
                dueDate = contract.dueDate,
                amount = contract.amount,
                currency = contract.currency,
                message = "$dueText$amountText",
                reminderType = "MANUAL_NUDGE"
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم إرسال إشعار التذكير للطرفين في المساحة المشتركة ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر إرسال التذكير."
            }
        }
    }

    fun sendReminderForMemo(memo: PaymentMemo) {
        val space = uiState.value.space ?: return
        isBusy.value = true
        viewModelScope.launch {
            val dueText = memo.dueDate?.takeIf { it.isNotBlank() }?.let {
                "موعد الدفع: $it · "
            }.orEmpty()
            val res = repository.sendBilateralPaymentReminder(
                spaceId = space.id,
                memberUids = space.memberUids,
                contractId = memo.linkedContractId,
                contractTitle = memo.title,
                dueDate = memo.dueDate,
                amount = memo.amount,
                currency = memo.currency,
                message = "${dueText}${AgreementFormatters.formatAmount(memo.amount)} ${memo.currency} (المُكلّف: ${memo.payerName})",
                reminderType = "MANUAL_NUDGE"
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم إرسال إشعار تذكير الدفع للطرفين ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر إرسال التذكير."
            }
        }
    }

    fun saveDocumentExpiryReminder(
        context: Context,
        doc: SpaceDocument,
        expiryDateIso: String,
        leadDays: Int,
        sourceSnippet: String?
    ) {
        val repo = expiryReminderRepository ?: return
        val reminderId = ExpiryReminderRepository.buildReminderId(
            spaceId = spaceId,
            documentId = doc.id
        )
        val docLabel = doc.title.ifBlank { doc.fileName }
        val saved = repo.upsertReminder(
            ContractExpiryReminder(
                id = reminderId,
                spaceId = spaceId,
                documentId = doc.id,
                documentName = docLabel,
                expiryDateIso = expiryDateIso,
                leadDays = leadDays,
                sourceSnippet = sourceSnippet,
                isEnabled = true
            )
        )
        ExpiryReminderScheduler.scheduleReminder(context, saved)
        ReminderHelper.checkAndPostExpiryReminders(context, listOf(saved)) { id, dateIso ->
            repo.markNotified(id, dateIso)
        }
        snackbarMessage.value = if (saved.leadDays == 0) {
            "تم تفعيل تذكير انتهاء «$docLabel» ليوم $expiryDateIso ✓"
        } else {
            "تم تفعيل تذكير انتهاء «$docLabel» ($expiryDateIso) قبل الموعد بـ ${saved.leadDays} يوم ✓"
        }
    }

    fun deleteDocumentExpiryReminder(context: Context, reminderId: String) {
        expiryReminderRepository?.deleteReminder(reminderId)
        ExpiryReminderScheduler.cancelReminder(context, reminderId)
        snackbarMessage.value = "تم إلغاء تذكير انتهاء المستند."
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    class Factory(
        private val spaceId: String,
        private val currentUserId: String,
        private val repository: ContractRepository,
        private val offlineCache: OfflineCacheRepository? = null,
        private val aiAnalyzer: ContractAiAnalyzer? = null,
        private val networkMonitor: NetworkMonitor? = null,
        private val encryptedPdfSyncManager: EncryptedPdfSyncManager? = null,
        private val expiryReminderRepository: ExpiryReminderRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SharedSpaceViewModel(
                spaceId = spaceId,
                currentUserId = currentUserId,
                repository = repository,
                offlineCache = offlineCache,
                aiAnalyzer = aiAnalyzer,
                networkMonitor = networkMonitor,
                encryptedPdfSyncManager = encryptedPdfSyncManager,
                expiryReminderRepository = expiryReminderRepository
            ) as T
        }
    }
}
