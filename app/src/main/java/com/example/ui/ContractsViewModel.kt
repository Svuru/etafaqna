package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.ContractStatus
import com.example.data.ContractType
import com.example.data.SharedSpace
import com.example.data.UserProfile
import com.example.notifications.ReminderHelper
import com.example.util.AgreementFormatters
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ContractFilter {
    ALL,
    DRAFT,
    PENDING_APPROVALS,
    SIGNED,
    COMPLETED
}

data class ContractFormState(
    val editingContract: ContractRecord? = null,
    val targetSpaceId: String? = null,
    val targetPartnerUid: String? = null,
    val contractType: ContractType = ContractType.PROMISSORY_NOTE,
    val title: String = "",
    val invitedPartyName: String = "",
    val invitedPartyContact: String = "",
    val terms: String = ContractType.PROMISSORY_NOTE.defaultTermsTemplate,
    val dueDate: String = "",
    val amountText: String = "",
    val requirePhoneVerification: Boolean = false,
    val errorMessage: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingContract != null
    val isInSharedSpace: Boolean get() = !targetSpaceId.isNullOrBlank() && !targetPartnerUid.isNullOrBlank()
}

data class ContractsHomeUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val userProfile: UserProfile? = null,
    val spaces: List<SharedSpace> = emptyList(),
    val allContracts: List<ContractRecord> = emptyList(),
    val filteredContracts: List<ContractRecord> = emptyList(),
    val searchQuery: String = "",
    val filter: ContractFilter = ContractFilter.ALL,
    val allCount: Int = 0,
    val upcomingCount: Int = 0,
    val completedCount: Int = 0,
    val formState: ContractFormState = ContractFormState(),
    val isSheetOpen: Boolean = false,
    val isJoinDialogOpen: Boolean = false,
    val joinCodeInput: String = "",
    val joinError: String? = null,
    val isJoining: Boolean = false,
    val pendingDelete: ContractRecord? = null,
    val snackbarMessage: String? = null
) {
    val hasAnyContracts: Boolean get() = allContracts.isNotEmpty()
}

private sealed interface ContractsStreamResult {
    data object Loading : ContractsStreamResult
    data class Success(val items: List<ContractRecord>) : ContractsStreamResult
    data class Error(val message: String) : ContractsStreamResult
}

class ContractsViewModel(
    private val currentUserId: String,
    private val repository: ContractRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(ContractFilter.ALL)
    private val formState = MutableStateFlow(ContractFormState())
    private val isSheetOpen = MutableStateFlow(false)
    private val isJoinDialogOpen = MutableStateFlow(false)
    private val joinCodeInput = MutableStateFlow("")
    private val joinError = MutableStateFlow<String?>(null)
    private val isJoining = MutableStateFlow(false)
    private val pendingDelete = MutableStateFlow<ContractRecord?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val contractsFlow: StateFlow<ContractsStreamResult> = repository.observeContracts(currentUserId)
        .map<List<ContractRecord>, ContractsStreamResult> { list ->
            val sorted = list.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
            ContractsStreamResult.Success(sorted)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(ContractsStreamResult.Error(rootError.localizedMessage ?: "تعذر تحميل العقود"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ContractsStreamResult.Loading
        )

    private val spacesFlow: StateFlow<List<SharedSpace>> = repository.observeSpaces(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val profileFlow: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    init {
        viewModelScope.launch {
            Firebase.auth.currentUser?.let { user ->
                repository.ensureUserProfile(user)
            }
        }
    }

    private data class UiOverlays(
        val form: ContractFormState,
        val sheetOpen: Boolean,
        val joinOpen: Boolean,
        val joinCode: String,
        val joinErr: String?,
        val joining: Boolean,
        val pendingDel: ContractRecord?,
        val snackbar: String?
    )

    private val overlayFlow = combine(
        combine(formState, isSheetOpen, isJoinDialogOpen, joinCodeInput) { f, s, j, jc ->
            listOf(f, s, j, jc)
        },
        combine(joinError, isJoining, pendingDelete, snackbarMessage) { je, jg, pd, sb ->
            listOf(je, jg, pd, sb)
        }
    ) { first, second ->
        UiOverlays(
            form = first[0] as ContractFormState,
            sheetOpen = first[1] as Boolean,
            joinOpen = first[2] as Boolean,
            joinCode = first[3] as String,
            joinErr = second[0] as String?,
            joining = second[1] as Boolean,
            pendingDel = second[2] as ContractRecord?,
            snackbar = second[3] as String?
        )
    }

    val uiState: StateFlow<ContractsHomeUiState> = combine(
        combine(contractsFlow, spacesFlow, profileFlow) { c, s, p -> Triple(c, s, p) },
        searchQuery,
        filter,
        overlayFlow
    ) { streams, query, activeFilter, overlays ->
        val contractsRes = streams.first
        val spaces = streams.second
        val profile = streams.third

        val contracts = when (contractsRes) {
            is ContractsStreamResult.Success -> contractsRes.items
            else -> emptyList()
        }
        val normalizedQuery = query.trim().lowercase()
        val filtered = contracts.filter { item ->
            val matchesFilter = when (activeFilter) {
                ContractFilter.ALL -> true
                ContractFilter.DRAFT -> item.statusEnum == ContractStatus.DRAFT
                ContractFilter.PENDING_APPROVALS -> item.statusEnum == ContractStatus.PENDING_APPROVALS
                ContractFilter.SIGNED -> item.statusEnum == ContractStatus.SIGNED
                ContractFilter.COMPLETED -> item.statusEnum == ContractStatus.COMPLETED
            }
            val matchesSearch = if (normalizedQuery.isEmpty()) {
                true
            } else {
                listOf(
                    item.title,
                    item.invitedPartyName,
                    item.creatorName,
                    item.inviteCode,
                    item.terms,
                    item.typeEnum.displayLabel
                ).joinToString(" ").lowercase().contains(normalizedQuery)
            }
            matchesFilter && matchesSearch
        }

        val upcomingCount = contracts.count { item ->
            if (item.statusEnum == ContractStatus.COMPLETED) return@count false
            val delta = AgreementFormatters.dayDelta(item.dueDate)
            delta != null && delta <= 7L
        }
        val completedCount = contracts.count { it.statusEnum == ContractStatus.COMPLETED }

        ContractsHomeUiState(
            isLoading = contractsRes is ContractsStreamResult.Loading,
            loadError = (contractsRes as? ContractsStreamResult.Error)?.message,
            userProfile = profile,
            spaces = spaces,
            allContracts = contracts,
            filteredContracts = filtered,
            searchQuery = query,
            filter = activeFilter,
            allCount = contracts.size,
            upcomingCount = upcomingCount,
            completedCount = completedCount,
            formState = overlays.form,
            isSheetOpen = overlays.sheetOpen,
            isJoinDialogOpen = overlays.joinOpen,
            joinCodeInput = overlays.joinCode,
            joinError = overlays.joinErr,
            isJoining = overlays.joining,
            pendingDelete = overlays.pendingDel,
            snackbarMessage = overlays.snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ContractsHomeUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(selected: ContractFilter) {
        filter.value = selected
    }

    fun openNewForm(openSheet: Boolean) {
        val defaultType = ContractType.PROMISSORY_NOTE
        formState.value = ContractFormState(
            contractType = defaultType,
            terms = defaultType.defaultTermsTemplate
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun openNewFormForSpace(space: SharedSpace, openSheet: Boolean = true) {
        val partnerUid = space.partnerUidFor(currentUserId) ?: return
        val partnerName = space.partnerNameFor(currentUserId)
        val partnerEmail = space.partnerEmailFor(currentUserId)
        val defaultType = ContractType.PROMISSORY_NOTE
        formState.value = ContractFormState(
            targetSpaceId = space.id,
            targetPartnerUid = partnerUid,
            contractType = defaultType,
            invitedPartyName = partnerName,
            invitedPartyContact = partnerEmail,
            terms = defaultType.defaultTermsTemplate
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun openEditForm(contract: ContractRecord, openSheet: Boolean) {
        if (contract.statusEnum.isLockedForEdits || contract.signatureCount > 0L) {
            snackbarMessage.value = "لا يمكن تعديل العقد بعد بدء التوقيع."
            return
        }
        formState.value = ContractFormState(
            editingContract = contract,
            contractType = contract.typeEnum,
            title = contract.title,
            invitedPartyName = contract.invitedPartyName,
            invitedPartyContact = contract.invitedPartyContact,
            terms = contract.terms,
            dueDate = contract.dueDate.orEmpty(),
            amountText = contract.amount?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            }.orEmpty(),
            requirePhoneVerification = contract.requirePhoneVerification
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun closeForm() {
        isSheetOpen.value = false
        formState.value = ContractFormState()
    }

    fun cancelEditInline() {
        formState.value = ContractFormState()
    }

    fun updateFormType(type: ContractType) {
        formState.update { current ->
            val shouldApplyTemplate = !current.isEditing && (
                current.terms.isBlank() ||
                    ContractType.entries.any { it.defaultTermsTemplate == current.terms }
                )
            current.copy(
                contractType = type,
                terms = if (shouldApplyTemplate) type.defaultTermsTemplate else current.terms
            )
        }
    }

    fun updateFormTitle(title: String) {
        formState.update { it.copy(title = title, errorMessage = null) }
    }

    fun updateFormPartyName(name: String) {
        formState.update { it.copy(invitedPartyName = name) }
    }

    fun updateFormPartyContact(contact: String) {
        formState.update { it.copy(invitedPartyContact = contact) }
    }

    fun updateFormTerms(terms: String) {
        formState.update { it.copy(terms = terms) }
    }

    fun updateFormDueDate(date: String) {
        formState.update { it.copy(dueDate = date) }
    }

    fun updateFormAmount(amount: String) {
        formState.update { it.copy(amountText = amount, errorMessage = null) }
    }

    fun updateFormRequirePhone(required: Boolean) {
        formState.update { it.copy(requirePhoneVerification = required) }
    }

    fun submitForm(sendForApproval: Boolean, onCreatedContract: ((String) -> Unit)? = null) {
        val current = formState.value
        val trimmedTitle = current.title.trim()
        if (trimmedTitle.isEmpty()) {
            formState.update { it.copy(errorMessage = "اكتب عنوان العقد أو الكمبيالة الأول.") }
            return
        }

        val parsedAmount: Double? = if (current.amountText.isBlank()) {
            null
        } else {
            val normalized = current.amountText
                .replace('٠', '0').replace('١', '1').replace('٢', '2')
                .replace('٣', '3').replace('٤', '4').replace('٥', '5')
                .replace('٦', '6').replace('٧', '7').replace('٨', '8')
                .replace('٩', '9').replace(',', '.')
            val value = normalized.toDoubleOrNull()
            if (value == null || value < 0.0) {
                formState.update { it.copy(errorMessage = "المبلغ لازم يكون صفر أو أكتر.") }
                return
            }
            value
        }

        formState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            val editing = current.editingContract
            if (editing != null) {
                val res = repository.updateDraftContract(
                    existing = editing,
                    contractType = current.contractType,
                    title = trimmedTitle,
                    invitedPartyName = current.invitedPartyName,
                    invitedPartyContact = current.invitedPartyContact,
                    terms = current.terms,
                    amount = parsedAmount,
                    currency = "جنيه",
                    dueDate = current.dueDate.ifBlank { null },
                    sendForApproval = sendForApproval,
                    requirePhoneVerification = current.requirePhoneVerification
                )
                if (res.isSuccess) {
                    isSheetOpen.value = false
                    formState.value = ContractFormState()
                    snackbarMessage.value = "تم تحديث المسودة بنجاح."
                } else {
                    formState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ التعديلات."
                        )
                    }
                }
            } else {
                val res = repository.createContract(
                    contractType = current.contractType,
                    title = trimmedTitle,
                    invitedPartyName = current.invitedPartyName,
                    invitedPartyContact = current.invitedPartyContact,
                    terms = current.terms,
                    amount = parsedAmount,
                    currency = "جنيه",
                    dueDate = current.dueDate.ifBlank { null },
                    sendForApproval = sendForApproval,
                    requirePhoneVerification = current.requirePhoneVerification,
                    spaceId = current.targetSpaceId,
                    partnerUid = current.targetPartnerUid
                )
                if (res.isSuccess) {
                    val createdId = res.getOrNull()
                    isSheetOpen.value = false
                    formState.value = ContractFormState()
                    snackbarMessage.value = if (current.isInSharedSpace) {
                        "تمت إضافة العقد في المساحة المشتركة بينكما."
                    } else if (sendForApproval) {
                        "تم إنشاء العقد وإصدار كود الدعوة."
                    } else {
                        "تم حفظ المسودة في أرشيفك."
                    }
                    if (createdId != null && (sendForApproval || current.isInSharedSpace)) {
                        onCreatedContract?.invoke(createdId)
                    }
                } else {
                    formState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = res.exceptionOrNull()?.localizedMessage ?: "تعذر حفظ العقد."
                        )
                    }
                }
            }
        }
    }

    fun openJoinDialog() {
        joinCodeInput.value = ""
        joinError.value = null
        isJoinDialogOpen.value = true
    }

    fun dismissJoinDialog() {
        isJoinDialogOpen.value = false
        joinError.value = null
    }

    fun updateJoinCode(code: String) {
        joinCodeInput.value = code.uppercase().filter { it.isLetterOrDigit() || it == '-' }.take(24)
        joinError.value = null
    }

    fun submitJoinByCode(onJoined: (String) -> Unit) {
        val code = joinCodeInput.value.trim()
        if (code.length < 6) {
            joinError.value = "أدخل كود الدعوة كامل (6 أحرف على الأقل)."
            return
        }
        isJoining.value = true
        joinError.value = null
        viewModelScope.launch {
            val res = repository.joinContractByInviteCode(code)
            isJoining.value = false
            if (res.isSuccess) {
                isJoinDialogOpen.value = false
                snackbarMessage.value = "تم الانضمام للعقد وإنشاء المساحة المشتركة بينكما."
                res.getOrNull()?.let(onJoined)
            } else {
                joinError.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر الانضمام بهذا الكود."
            }
        }
    }

    fun requestDeleteDraft(contract: ContractRecord) {
        if (contract.signatureCount > 0L || contract.statusEnum != ContractStatus.DRAFT) {
            snackbarMessage.value = "لا يمكن حذف العقود المرسلة أو الموقّعة حفاظًا على السجل."
            return
        }
        pendingDelete.value = contract
    }

    fun dismissDeleteDraft() {
        pendingDelete.value = null
    }

    fun confirmDeleteDraft() {
        val target = pendingDelete.value ?: return
        pendingDelete.value = null
        viewModelScope.launch {
            val res = repository.deleteDraftContract(target)
            snackbarMessage.value = if (res.isSuccess) {
                "تم حذف المسودة."
            } else {
                "تعذر حذف المسودة."
            }
        }
    }

    fun showMessage(message: String) {
        snackbarMessage.value = message
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    fun checkDueReminders(context: Context) {
        val list = uiState.value.allContracts
        if (list.isNotEmpty()) {
            ReminderHelper.checkAndPostDueReminders(context, list)
        }
    }

    class Factory(
        private val currentUserId: String,
        private val repository: ContractRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ContractsViewModel(currentUserId, repository) as T
        }
    }
}
