package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.ContractSignature
import com.example.data.UserProfile
import com.example.util.CryptoAndPdfUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ContractDetailUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val contract: ContractRecord? = null,
    val signatures: List<ContractSignature> = emptyList(),
    val attachments: List<ContractAttachment> = emptyList(),
    val auditLogs: List<ContractAuditLog> = emptyList(),
    val userProfile: UserProfile? = null,
    val isBusy: Boolean = false,
    val snackbarMessage: String? = null
)

private sealed interface DetailStream<out T> {
    data object Loading : DetailStream<Nothing>
    data class Data<T>(val value: T) : DetailStream<T>
    data class Error(val message: String) : DetailStream<Nothing>
}

class ContractDetailViewModel(
    private val contractId: String,
    private val currentUserId: String,
    private val repository: ContractRepository
) : ViewModel() {

    private val isBusy = MutableStateFlow(false)
    private val snackbarMessage = MutableStateFlow<String?>(null)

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

    private var lastSyncedMemberCount = 0

    val uiState: StateFlow<ContractDetailUiState> = combine(
        combine(contractStream, signaturesStream, attachmentsStream, auditStream) { c, s, a, l ->
            listOf(c, s, a, l)
        },
        combine(profileStream, isBusy, snackbarMessage) { p, b, m ->
            Triple(p, b, m)
        }
    ) { first, second ->
        @Suppress("UNCHECKED_CAST")
        val cStream = first[0] as DetailStream<ContractRecord?>
        @Suppress("UNCHECKED_CAST")
        val sigs = first[1] as List<ContractSignature>
        @Suppress("UNCHECKED_CAST")
        val atts = first[2] as List<ContractAttachment>
        @Suppress("UNCHECKED_CAST")
        val logs = first[3] as List<ContractAuditLog>
        val profile = second.first
        val busy = second.second
        val msg = second.third

        val contract = (cStream as? DetailStream.Data)?.value
        if (contract != null &&
            contract.creatorId == currentUserId &&
            contract.memberUids.size > lastSyncedMemberCount
        ) {
            lastSyncedMemberCount = contract.memberUids.size
            viewModelScope.launch { repository.syncSubcollectionMembership(contract) }
        }

        ContractDetailUiState(
            isLoading = cStream is DetailStream.Loading,
            errorMessage = (cStream as? DetailStream.Error)?.message,
            contract = contract,
            signatures = sigs,
            attachments = atts,
            auditLogs = logs,
            userProfile = profile,
            isBusy = busy,
            snackbarMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ContractDetailUiState())

    fun attachImage(context: Context, uri: Uri, defaultName: String = "document_photo.jpg") {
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
            val res = repository.addAttachment(
                contract = contract,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = processed.previewBase64
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم إرفاق المستند وحفظ بصمته الرقمية."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ المرفق."
            }
        }
    }

    fun attachPdfDocument(context: Context, uri: Uri) {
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
            val res = repository.addAttachment(
                contract = contract,
                fileName = processed.fileName,
                mimeType = processed.mimeType,
                sizeBytes = processed.sizeBytes,
                sha256Hash = processed.sha256Hash,
                previewBase64 = null
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم أرشفة بصمة ملف PDF في العقد."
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

    fun signContract(signatureSvgPath: String) {
        val state = uiState.value
        val contract = state.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val res = repository.signContract(
                contract = contract,
                signatureSvgPath = signatureSvgPath,
                userProfile = state.userProfile
            )
            isBusy.value = false
            snackbarMessage.value = if (res.isSuccess) {
                "تم تسجيل توقيعك الرقمي في سجل العقد."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تسجيل التوقيع."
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

    fun exportVerifiablePdf(context: Context, onReady: (File) -> Unit) {
        val state = uiState.value
        val contract = state.contract ?: return
        isBusy.value = true
        viewModelScope.launch {
            val pdfResult = runCatching {
                withContext(Dispatchers.IO) {
                    CryptoAndPdfUtils.generateVerifiableContractPdf(
                        context = context,
                        contract = contract,
                        signatures = state.signatures,
                        attachments = state.attachments,
                        auditLogs = state.auditLogs
                    )
                }
            }
            isBusy.value = false
            if (pdfResult.isSuccess) {
                onReady(pdfResult.getOrThrow())
            } else {
                snackbarMessage.value = "تعذر إنشاء ملف PDF."
            }
        }
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    class Factory(
        private val contractId: String,
        private val currentUserId: String,
        private val repository: ContractRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ContractDetailViewModel(contractId, currentUserId, repository) as T
        }
    }
}
