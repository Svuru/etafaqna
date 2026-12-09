package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.model.AgreementApprovalRecord
import com.egycloud.secureid.model.AgreementCanonicalInput
import com.example.ai.AiAnalysisUiState
import com.example.ai.ContractAiAnalyzer
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.ContractSignature
import com.example.data.DocumentCategory
import com.example.data.EncryptedPdfSyncManager
import com.example.data.ExpiryReminderRepository
import com.example.data.UserProfile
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ContractDetailUiState(
    val isLoading: Boolean = true,
    val isOfflineMode: Boolean = false,
    val errorMessage: String? = null,
    val contract: ContractRecord? = null,
    val signatures: List<ContractSignature> = emptyList(),
    val currentVersionSignatures: List<ContractSignature> = emptyList(),
    val supersededSignatureCount: Int = 0,
    val attachments: List<ContractAttachment> = emptyList(),
    val selectedAttachmentCategory: DocumentCategory? = null,
    val auditLogs: List<ContractAuditLog> = emptyList(),
    val approvals: List<AgreementApprovalRecord> = emptyList(),
    val isCurrentUserApprovalValid: Boolean = false,
    val hasSupersededApprovalForCurrentUser: Boolean = false,
    val userProfile: UserProfile? = null,
    val isBusy: Boolean = false,
    val snackbarMessage: String? = null,
    val aiAnalysisState: AiAnalysisUiState = AiAnalysisUiState.Idle,
    val docExpiryCandidates: Map<String, List<ExtractedExpiryDateCandidate>> = emptyMap(),
    val extractedExpiryCandidates: List<ExtractedExpiryDateCandidate> = emptyList(),
    val expiryReminders: List<ContractExpiryReminder> = emptyList()
)

private sealed interface DetailStream<out T> {
    data object Loading : DetailStream<Nothing>
    data class Data<T>(val value: T) : DetailStream<T>
    data class Error(val message: String) : DetailStream<Nothing>
}

class ContractDetailViewModel(
    private val contractId: String,
    private val currentUserId: String,
    private val repository: ContractRepository,
    private val offlineCache: OfflineCacheRepository? = null,
    private val aiAnalyzer: ContractAiAnalyzer? = null,
    private val networkMonitor: NetworkMonitor? = null,
    private val encryptedPdfSyncManager: EncryptedPdfSyncManager? = null,
    private val expiryReminderRepository: ExpiryReminderRepository? = null
) : ViewModel() {

    private val aiTargetKey = "contract_$contractId"
    private val isBusy = MutableStateFlow(false)
    private val snackbarMessage = MutableStateFlow<String?>(null)
    private val selectedAttachmentCategory = MutableStateFlow<DocumentCategory?>(null)
    private val transientAiState = MutableStateFlow<AiAnalysisUiState>(AiAnalysisUiState.Idle)
    private val backfilledAttachmentIds = mutableSetOf<String>()

    private val contractStream: StateFlow<DetailStream<ContractRecord?>> =
        repository.observeContract(contractId)
            .map<ContractRecord?, DetailStream<ContractRecord?>> { DetailStream.Data(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(DetailStream.Error((firestoreError ?: error).localizedMessage ?: "تعذر تحميل بيانات العقد"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DetailStream.Loading)

    private val signaturesStream = repository.observeSignatures(contractId, currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val attachmentsStream = repository.observeAttachments(contractId, currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val auditStream = repository.observeAuditLogs(contractId, currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val profileStream = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val approvalsStream = repository.observeAgreementApprovals(contractId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var lastSyncedMemberCount = 0

    private val isOnlineStream: StateFlow<Boolean> = (networkMonitor?.isOnline ?: flowOf(true))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), networkMonitor?.isCurrentlyOnline() ?: true)

    private val cachedAiStream = (offlineCache?.observeAiAnalysis(aiTargetKey) ?: flowOf(null))
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    init {
        viewModelScope.launch(Dispatchers.Default) {
            attachmentsStream.collect { list ->
                list.forEach { att ->
                    if (att.extractedText.isNullOrBlank() &&
                        !att.previewBase64.isNullOrBlank() &&
                        backfilledAttachmentIds.add(att.id)
                    ) {
                        val extracted = DocumentOcrHelper.extractTextFromPreviewBase64(att.previewBase64)
                        if (!extracted.isNullOrBlank()) {
                            repository.updateCachedAttachmentOcr(att.id, extracted)
                        }
                    }
                }
            }
        }
    }

    private val aiUiStateFlow = combine(transientAiState, cachedAiStream) { transient, cached ->
        when (transient) {
            is AiAnalysisUiState.Loading,
            is AiAnalysisUiState.Error -> transient
            is AiAnalysisUiState.Success -> cached?.let { AiAnalysisUiState.Success(it) } ?: transient
            AiAnalysisUiState.Idle -> cached?.let { AiAnalysisUiState.Success(it) } ?: AiAnalysisUiState.Idle
        }
    }

    private val expiryRemindersStream: StateFlow<List<ContractExpiryReminder>> =
        (expiryReminderRepository?.reminders ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private data class DetailMetaBundle(
        val profile: UserProfile?,
        val busy: Boolean,
        val snackbar: String?,
        val selectedAttCategory: DocumentCategory?
    )

    private val detailMetaFlow = combine(
        profileStream,
        isBusy,
        snackbarMessage,
        selectedAttachmentCategory,
        approvalsStream
    ) { p, b, m, cat, apps ->
        DetailMetaBundle(p, b, m, cat) to apps
    }

    val uiState: StateFlow<ContractDetailUiState> = combine(
        combine(contractStream, signaturesStream, attachmentsStream, auditStream) { c, s, a, l ->
            listOf(c, s, a, l)
        },
        detailMetaFlow,
        combine(isOnlineStream, aiUiStateFlow, expiryRemindersStream) { online, ai, reminders ->
            Triple(online, ai, reminders)
        }
    ) { first, metaAndApprovals, third ->
        val meta = metaAndApprovals.first
        val approvals = metaAndApprovals.second
        @Suppress("UNCHECKED_CAST")
        val cStream = first[0] as DetailStream<ContractRecord?>
        @Suppress("UNCHECKED_CAST")
        val sigs = first[1] as List<ContractSignature>
        @Suppress("UNCHECKED_CAST")
        val atts = first[2] as List<ContractAttachment>
        @Suppress("UNCHECKED_CAST")
        val logs = first[3] as List<ContractAuditLog>
        val profile = meta.profile
        val busy = meta.busy
        val msg = meta.snackbar

        val contract = (cStream as? DetailStream.Data)?.value
        if (contract != null &&
            contract.creatorId == currentUserId &&
            contract.memberUids.size > lastSyncedMemberCount
        ) {
            lastSyncedMemberCount = contract.memberUids.size
            viewModelScope.launch { repository.syncSubcollectionMembership(contract) }
        }

        val currentUserValidApproval = if (contract != null) {
            approvals.any { app ->
                app.uid == currentUserId && AgreementIntegrityEngine.isApprovalValidForCurrentContract(
                    approval = app,
                    currentSnapshotHash = contract.snapshotHash,
                    currentVersion = contract.effectiveVersion
                )
            }
        } else false

        val hasSupersededApproval = if (contract != null && !currentUserValidApproval) {
            approvals.any { it.uid == currentUserId }
        } else false

        val docExpiryMap = atts.associate { att ->
            att.id to DocumentOcrHelper.extractExpiryDatesFromText(att.extractedText)
        }.filterValues { it.isNotEmpty() }

        val mergedCandidates = docExpiryMap.values
            .flatten()
            .sortedByDescending { it.confidenceScore }
            .distinctBy { it.isoDate }

        val relevantReminders = third.third.filter { rem ->
            rem.contractId == contractId ||
                (!contract?.spaceId.isNullOrBlank() && rem.spaceId == contract?.spaceId)
        }

        val currentVersionSigs = filterCurrentVersionSignatures(sigs, contract)
        val supersededSigCount = if (contract != null) (sigs.size - currentVersionSigs.size).coerceAtLeast(0) else 0

        ContractDetailUiState(
            isLoading = cStream is DetailStream.Loading,
            isOfflineMode = !third.first,
            errorMessage = (cStream as? DetailStream.Error)?.message,
            contract = contract,
            signatures = sigs,
            currentVersionSignatures = currentVersionSigs,
            supersededSignatureCount = supersededSigCount,
            attachments = atts,
            selectedAttachmentCategory = meta.selectedAttCategory,
            auditLogs = logs,
            approvals = approvals,
            isCurrentUserApprovalValid = currentUserValidApproval,
            hasSupersededApprovalForCurrentUser = hasSupersededApproval,
            userProfile = profile,
            isBusy = busy,
            snackbarMessage = msg,
            aiAnalysisState = third.second,
            docExpiryCandidates = docExpiryMap,
            extractedExpiryCandidates = mergedCandidates,
            expiryReminders = relevantReminders
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ContractDetailUiState())

    companion object {
        fun filterCurrentVersionSignatures(
            signatures: List<ContractSignature>,
            contract: ContractRecord?
        ): List<ContractSignature> {
            if (contract == null) return emptyList()
            val expectedHash = contract.snapshotHash
            val expectedVersion = contract.effectiveVersion
            return signatures.filter { sig ->
                sig.acceptedTerms &&
                    sig.contractHashAtSigning.equals(expectedHash, ignoreCase = true) &&
                    (sig.contractVersion == null || sig.contractVersion == expectedVersion)
            }
        }
    }

    fun recordExplicitApproval(
        authMethod: String,
        strongAuthGrantId: String? = null
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.recordExplicitAgreementApproval(contract, authMethod, strongAuthGrantId)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تسجيل موافقتك الصريحة على الإصدار ${contract.effectiveVersion} بالبصمة الرقمية ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تسجيل الموافقة الصريحة."
            }
        }
    }

    fun onAttachmentCategorySelected(category: DocumentCategory?) {
        selectedAttachmentCategory.value = category
    }

    fun updateContractCategorization(category: DocumentCategory, tags: List<String>) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.updateContractCategorization(contract, category, tags)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تحديث تصنيف العقد إلى ${category.displayLabel} ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث التصنيف والوسوم."
            }
        }
    }

    fun updateAttachmentCategorization(
        attachment: ContractAttachment,
        category: DocumentCategory,
        tags: List<String>
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.updateAttachmentCategorization(contract, attachment, category, tags)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تحديث تصنيف المرفق إلى ${category.displayLabel} ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث تصنيف المرفق."
            }
        }
    }

    fun attachImage(
        context: Context,
        uri: Uri,
        defaultName: String = "document_photo.jpg",
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val contract = uiState.value.contract ?: return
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
            val res = repository.addAttachment(
                contract = contract,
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
                    "تم إرفاق المستند واستخراج النص للبحث الشامل ✓"
                } else {
                    "تم إرفاق المستند وحفظ بصمته الرقمية."
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المرفق."
            }
        }
    }

    fun attachScannedDocument(
        title: String,
        processed: com.example.util.ProcessedAttachment,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val cleanName = title.trim()
                .takeIf { it.isNotBlank() }
                ?.let { "${it.take(80)}.jpg" }
                ?: processed.fileName
            val res = repository.addAttachment(
                contract = contract,
                fileName = cleanName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64,
                extractedText = processed.extractedText,
                category = category,
                tags = tags
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                if (!processed.extractedText.isNullOrBlank()) {
                    "تم مسح المستند وقصّه وتحسينه واستخراج النص ✓"
                } else {
                    "تم مسح المستند وقصّه وتحسينه وحفظ بصمته الرقمية ✓"
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المستند الممسوح."
            }
        }
    }

    fun attachGeneratedPdf(
        title: String,
        processed: ProcessedAttachment,
        pdfFile: File? = null,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.addAttachment(
                contract = contract,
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
                    scopeTag = "contracts",
                    parentId = contract.id,
                    sha256Hash = processed.sha256Hash
                )
            }
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم دمج الصور الممسوحة وأرشفتها كملف PDF واحد ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ ملف PDF."
            }
        }
    }

    fun attachPdfDocument(
        context: Context,
        uri: Uri,
        category: DocumentCategory? = null,
        tags: List<String> = emptyList()
    ) {
        val contract = uiState.value.contract ?: return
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
            val res = repository.addAttachment(
                contract = contract,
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
                    scopeTag = "contracts",
                    parentId = contract.id,
                    sha256Hash = processed.sha256Hash
                )
            }
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                if (!ocrText.isNullOrBlank()) {
                    "تمت أرشفة ملف PDF واستخراج النص للبحث ✓"
                } else {
                    "تم أرشفة بصمة ملف PDF في العقد."
                }
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المرفق."
            }
        }
    }

    fun deleteAttachment(attachment: ContractAttachment) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.deleteAttachment(contract, attachment)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم حذف المرفق."
            } else {
                "تعذر حذف المرفق."
            }
        }
    }

    fun signContract(
        signatureSvgPath: String,
        signatureImageBase64: String,
        signatureHash: String,
        strongAuthGrantId: String? = null
    ) {
        val state = uiState.value
        val contract = state.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.signContract(
                contract = contract,
                signatureSvgPath = signatureSvgPath,
                signatureImageBase64 = signatureImageBase64,
                signatureHash = signatureHash,
                userProfile = state.userProfile,
                strongAuthGrantId = strongAuthGrantId
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم حفظ صورة التوقيع الرقمي وبصمة التشفير في سجل العقد ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تسجيل التوقيع."
            }
        }
    }

    fun sendContractPaymentReminder() {
        val contract = uiState.value.contract ?: return
        val spaceId = contract.spaceId?.takeIf { it.isNotBlank() }
        if (spaceId == null || contract.memberUids.size != 2) {
            snackbarMessage.value = "اربط الطرف الآخر في المساحة المشتركة أولاً لإرسال تذكير دفع للطرفين."
            return
        }
        isBusy.value = true
        viewModelScope.launch {
            val dueNote = contract.dueDate?.takeIf { it.isNotBlank() }?.let { "موعد الاستحقاق: $it" } ?: "تذكير بمراجعة السداد"
            val amountNote = contract.amount?.let { " · المبلغ: ${com.example.util.AgreementFormatters.formatAmount(it)} ${contract.currency}" }.orEmpty()
            val res = repository.sendBilateralPaymentReminder(
                spaceId = spaceId,
                memberUids = contract.memberUids,
                contractId = contract.id,
                contractTitle = contract.title,
                dueDate = contract.dueDate,
                amount = contract.amount,
                currency = contract.currency,
                message = "$dueNote$amountNote",
                reminderType = "MANUAL_NUDGE"
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم إرسال تذكير الدفع للطرفين في المساحة المشتركة ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر إرسال التذكير."
            }
        }
    }

    fun markCompleted() {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.markContractCompleted(contract)
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم إتمام العقد وإغلاقه نهائيًا."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر إتمام العقد."
            }
        }
    }

    fun createSignedAmendment(
        newTitle: String,
        newTerms: String,
        onCreated: (String) -> Unit
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.createSignedContractAmendment(
                original = contract,
                newTitle = newTitle,
                newTerms = newTerms
            )
            isBusy.value = false
            res.onSuccess { newId ->
                snackbarMessage.value = "تم إنشاء الملحق الجديد مع الحفاظ الكامل على توقيعات العقد الأصلي ✓"
                onCreated(newId)
            }.onFailure { err ->
                snackbarMessage.value = err.localizedMessage ?: "تعذر إنشاء الملحق."
            }
        }
    }

    fun exportVerifiablePdf(context: Context, onReady: (File) -> Unit) =
        exportFormalPdfFromFirestore(context, onReady)

    fun exportFormalPdfFromFirestore(context: Context, onReady: (File) -> Unit) {
        val state = uiState.value
        val fallbackContract = state.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val pdfResult = runCatching {
                val bundleRes = repository.fetchFormalContractBundle(contractId)
                val bundle = bundleRes.getOrNull()
                withContext(Dispatchers.IO) {
                    if (bundle != null) {
                        CryptoAndPdfUtils.generateFormalPrintableContractPdf(
                            context = context,
                            contract = bundle.contract,
                            signatures = bundle.signatures,
                            attachments = bundle.attachments,
                            auditLogs = bundle.auditLogs,
                            sharedSpace = bundle.sharedSpace
                        )
                    } else {
                        CryptoAndPdfUtils.generateFormalPrintableContractPdf(
                            context = context,
                            contract = fallbackContract,
                            signatures = state.signatures,
                            attachments = state.attachments,
                            auditLogs = state.auditLogs,
                            sharedSpace = null
                        )
                    }
                }
            }
            isBusy.value = false
            if (pdfResult.isSuccess) {
                val pdfFile = pdfResult.getOrThrow()
                val pdfSha256 = withContext(Dispatchers.IO) {
                    runCatching { CryptoAndPdfUtils.sha256Hex(pdfFile.readBytes()) }.getOrNull()
                }
                if (!pdfSha256.isNullOrBlank()) {
                    val currentContract = uiState.value.contract ?: fallbackContract
                    runCatching { repository.recordExportedPdfHash(currentContract, pdfSha256) }
                }
                encryptedPdfSyncManager?.onPdfFileReady(
                    file = pdfFile,
                    fileName = pdfFile.name,
                    scopeTag = "contracts_formal",
                    parentId = contractId
                )
                onReady(pdfFile)
            } else {
                snackbarMessage.value = "تعذر إنشاء النسخة الرسمية للطباعة PDF."
            }
        }
    }

    fun exportScannedAttachmentsAsPdf(context: Context, onReady: (File) -> Unit) {
        val state = uiState.value
        val contract = state.contract ?: return
        val attachments = state.attachments.filter { !it.previewBase64.isNullOrBlank() }
        if (attachments.isEmpty()) {
            snackbarMessage.value = "لا توجد صور ممسوحة أو مرفقات بصرية لتحويلها إلى PDF."
            return
        }
        isBusy.value = true
        viewModelScope.launch {
            val pdfResult = runCatching {
                withContext(Dispatchers.IO) {
                    CryptoAndPdfUtils.generateScannedPdfFromAttachments(
                        context = context,
                        title = "مرفقات ${contract.title}",
                        attachments = attachments
                    )
                }
            }.getOrNull()
            isBusy.value = false
            if (pdfResult != null) {
                encryptedPdfSyncManager?.onPdfFileReady(
                    file = pdfResult,
                    fileName = pdfResult.name,
                    scopeTag = "contracts_scans",
                    parentId = contract.id
                )
                onReady(pdfResult)
            } else {
                snackbarMessage.value = "تعذر تحويل الصور الممسوحة إلى ملف PDF واحد."
            }
        }
    }

    fun sendContractInvite(
        invitedName: String,
        invitedContact: String,
        onComplete: () -> Unit = {}
    ) {
        val contract = uiState.value.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.sendContractInvite(contract, invitedName, invitedContact)
            isBusy.value = false
            if (res.isSuccess) {
                snackbarMessage.value = "تم تسجيل الدعوة وتجهيز الرابط الآمن للطرف الآخر."
                onComplete()
            } else {
                snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ بيانات الدعوة."
            }
        }
    }

    fun analyzeContractWithAi() {
        val analyzer = aiAnalyzer ?: run {
            transientAiState.value = AiAnalysisUiState.Error("محرك الذكاء الاصطناعي غير مهيأ.")
            return
        }
        val state = uiState.value
        val contract = state.contract ?: return
        if (state.isOfflineMode) {
            transientAiState.value = AiAnalysisUiState.Error(
                "يتطلب التحليل الجديد اتصالًا بالإنترنت. يمكنك عرض آخر ملخص محفوظ عند توفره."
            )
            return
        }
        transientAiState.value = AiAnalysisUiState.Loading
        viewModelScope.launch {
            val amountStr = contract.amount?.let {
                "${AgreementFormatters.formatAmount(it)} ${contract.currency}"
            } ?: "غير محدد"
            val dueStr = contract.dueDate?.takeIf { it.isNotBlank() } ?: "غير محدد"
            val meta = buildString {
                append("نوع العقد: ${contract.typeEnum.displayLabel} | ")
                append("الحالة: ${contract.statusEnum.displayLabel} | ")
                append("المنشئ: ${contract.creatorName} | ")
                if (contract.invitedPartyName.isNotBlank()) {
                    append("الطرف الآخر: ${contract.invitedPartyName} | ")
                }
                append("المبلغ: $amountStr | ")
                append("موعد الاستحقاق: $dueStr")
            }
            val ocrList = state.attachments.mapNotNull { att ->
                att.extractedText?.takeIf { it.isNotBlank() }?.let { txt ->
                    "مرفق (${att.fileName}): $txt"
                }
            }
            val firstPreviewBitmap = withContext(Dispatchers.IO) {
                state.attachments.firstNotNullOfOrNull { att ->
                    CryptoAndPdfUtils.decodePreviewBitmap(att.previewBase64)
                }
            }
            val res = analyzer.analyzeAgreementOrDocument(
                title = contract.title,
                bodyText = contract.terms,
                ocrTexts = ocrList,
                metadataSummary = meta,
                previewBitmap = firstPreviewBitmap,
                sourceHash = contract.snapshotHash
            )
            res.onSuccess { summary ->
                offlineCache?.saveAiAnalysis(
                    targetKey = aiTargetKey,
                    targetId = contract.id,
                    targetType = "CONTRACT",
                    result = summary
                )
                transientAiState.value = AiAnalysisUiState.Success(summary)
                snackbarMessage.value = "تم إنشاء الملخص الذكي وقائمة الالتزامات ✓"
            }.onFailure { err ->
                transientAiState.value = AiAnalysisUiState.Error(
                    err.localizedMessage ?: "تعذر تحليل العقد بالذكاء الاصطناعي."
                )
            }
        }
    }

    fun toggleObligationCompleted(obligationId: String) {
        viewModelScope.launch {
            offlineCache?.toggleObligationCompleted(aiTargetKey, obligationId)
        }
    }

    fun saveExpiryReminder(
        context: Context,
        documentId: String?,
        documentName: String,
        expiryDateIso: String,
        leadDays: Int,
        sourceSnippet: String?
    ) {
        val repo = expiryReminderRepository ?: return
        val contract = uiState.value.contract
        val reminderId = ExpiryReminderRepository.buildReminderId(
            contractId = contractId,
            spaceId = contract?.spaceId,
            documentId = documentId
        )
        val saved = repo.upsertReminder(
            ContractExpiryReminder(
                id = reminderId,
                contractId = contractId,
                spaceId = contract?.spaceId,
                documentId = documentId,
                documentName = documentName,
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
            "تم تفعيل تذكير انتهاء العقد ليوم $expiryDateIso ✓"
        } else {
            "تم تفعيل تذكير انتهاء العقد ($expiryDateIso) قبل الموعد بـ ${saved.leadDays} يوم ✓"
        }
    }

    fun deleteExpiryReminder(context: Context, reminderId: String) {
        expiryReminderRepository?.deleteReminder(reminderId)
        ExpiryReminderScheduler.cancelReminder(context, reminderId)
        snackbarMessage.value = "تم إلغاء تذكير انتهاء العقد."
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    class Factory(
        private val contractId: String,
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
            return ContractDetailViewModel(
                contractId = contractId,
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
