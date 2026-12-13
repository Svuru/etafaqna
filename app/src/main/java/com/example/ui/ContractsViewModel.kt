package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ContractAttachment
import com.example.data.ContractExpiryReminder
import com.example.data.ContractRecord
import com.example.data.ContractRepository
import com.example.data.ContractStatus
import com.example.data.ContractType
import com.example.data.DocumentCategory
import com.example.data.DocumentTagHelper
import com.example.data.ExpiryReminderRepository
import com.example.data.InviteLookup
import com.example.data.PaymentMemo
import com.example.data.SharedSpace
import com.example.data.SpaceDocument
import com.example.data.SpacePaymentReminder
import com.example.data.UserProfile
import com.example.notifications.ReminderHelper
import com.example.util.AgreementFormatters
import com.example.util.DocumentOcrHelper
import com.example.util.NetworkMonitor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class ContractFilter {
    ALL,
    DRAFT,
    PENDING_APPROVALS,
    SIGNED,
    COMPLETED
}

enum class SharedSpaceFilter(val label: String) {
    ALL("الكل"),
    ACTIVE_CONTRACTS("عقود جارية"),
    LAST_7_DAYS("آخر ٧ أيام"),
    THIS_MONTH("هذا الشهر")
}

enum class HomeDocumentSource {
    SPACE_DOCUMENT,
    CONTRACT_ATTACHMENT
}

data class HomeCategorizedDocumentItem(
    val id: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val category: DocumentCategory,
    val tags: List<String>,
    val source: HomeDocumentSource,
    val parentId: String,
    val parentLabel: String,
    val uploaderName: String,
    val matchedSnippet: String? = null
)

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
    val requireFreshApproval: Boolean = false,
    val category: DocumentCategory? = null,
    val categoryExplicitlyChosen: Boolean = false,
    val tags: List<String> = emptyList(),
    val ocrAutofillSummary: String? = null,
    val errorMessage: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingContract != null
    val isInSharedSpace: Boolean get() = !targetSpaceId.isNullOrBlank() && !targetPartnerUid.isNullOrBlank()
    val effectiveCategory: DocumentCategory get() = category ?: DocumentCategory.fromContractType(contractType)
}

data class ContractsHomeUiState(
    val isLoading: Boolean = true,
    val isOfflineMode: Boolean = false,
    val loadError: String? = null,
    val userProfile: UserProfile? = null,
    val spaces: List<SharedSpace> = emptyList(),
    val filteredSpaces: List<SharedSpace> = emptyList(),
    val spaceSearchQuery: String = "",
    val spaceFilter: SharedSpaceFilter = SharedSpaceFilter.ALL,
    val spaceSelectedDate: String? = null,
    val spaceMatchedContractHint: Map<String, String> = emptyMap(),
    val spaceMatchedDocumentHint: Map<String, String> = emptyMap(),
    val contractMatchedOcrHint: Map<String, String> = emptyMap(),
    val incomingInvites: List<InviteLookup> = emptyList(),
    val allContracts: List<ContractRecord> = emptyList(),
    val filteredContracts: List<ContractRecord> = emptyList(),
    val searchQuery: String = "",
    val filter: ContractFilter = ContractFilter.ALL,
    val selectedCategory: DocumentCategory? = null,
    val selectedTag: String? = null,
    val categoryCounts: Map<DocumentCategory, Int> = emptyMap(),
    val totalCategorizedCount: Int = 0,
    val availableTags: List<String> = emptyList(),
    val categorizedDocuments: List<HomeCategorizedDocumentItem> = emptyList(),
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
    val snackbarMessage: String? = null,
    val pendingPaymentMemos: List<PaymentMemo> = emptyList(),
    val bilateralPaymentReminders: List<SpacePaymentReminder> = emptyList(),
    val upcomingExpiryReminders: List<ContractExpiryReminder> = emptyList()
) {
    val hasAnyContracts: Boolean get() = allContracts.isNotEmpty()
    val hasAnySpaces: Boolean get() = spaces.isNotEmpty()
}

private sealed interface ContractsStreamResult {
    data object Loading : ContractsStreamResult
    data class Success(val items: List<ContractRecord>) : ContractsStreamResult
    data class Error(val message: String) : ContractsStreamResult
}

class ContractsViewModel(
    private val currentUserId: String,
    private val repository: ContractRepository,
    private val networkMonitor: NetworkMonitor? = null,
    private val expiryReminderRepository: ExpiryReminderRepository? = null
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(ContractFilter.ALL)
    private val selectedCategory = MutableStateFlow<DocumentCategory?>(null)
    private val selectedTag = MutableStateFlow<String?>(null)
    private val spaceSearchQuery = MutableStateFlow("")
    private val spaceFilter = MutableStateFlow(SharedSpaceFilter.ALL)
    private val spaceSelectedDate = MutableStateFlow<String?>(null)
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

    private val incomingInvitesFlow: StateFlow<List<InviteLookup>> = repository.observeIncomingInvites(currentUserId)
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

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pendingMemosFlow: StateFlow<List<PaymentMemo>> = spacesFlow
        .flatMapLatest { spaces ->
            repository.observeAllMyPendingPaymentMemos(currentUserId, spaces.map { it.id })
        }
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val bilateralRemindersFlow: StateFlow<List<SpacePaymentReminder>> = spacesFlow
        .flatMapLatest { spaces ->
            repository.observeAllMyPaymentReminders(currentUserId, spaces.map { it.id })
        }
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    private val backfilledDocIds = mutableSetOf<String>()
    private val backfilledAttIds = mutableSetOf<String>()

    private val isOnlineFlow: StateFlow<Boolean> = (networkMonitor?.isOnline ?: flowOf(true))
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = networkMonitor?.isCurrentlyOnline() ?: true
        )

    private val cachedSpaceDocsFlow: StateFlow<List<SpaceDocument>> =
        repository.observeAllCachedSpaceDocuments(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    private val cachedAttachmentsFlow: StateFlow<List<Pair<String, ContractAttachment>>> =
        repository.observeAllCachedContractAttachments(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    init {
        viewModelScope.launch {
            Firebase.auth.currentUser?.let { user ->
                repository.ensureUserProfile(user)
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            cachedSpaceDocsFlow.collect { docs ->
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
        viewModelScope.launch(Dispatchers.Default) {
            cachedAttachmentsFlow.collect { items ->
                items.forEach { (_, att) ->
                    if (att.extractedText.isNullOrBlank() &&
                        !att.previewBase64.isNullOrBlank() &&
                        backfilledAttIds.add(att.id)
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

    private val expiryRemindersFlow: StateFlow<List<ContractExpiryReminder>> =
        (expiryReminderRepository?.reminders ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private data class UiOverlays(
        val form: ContractFormState,
        val sheetOpen: Boolean,
        val joinOpen: Boolean,
        val joinCode: String,
        val joinErr: String?,
        val joining: Boolean,
        val pendingDel: ContractRecord?,
        val snackbar: String?,
        val expiryReminders: List<ContractExpiryReminder>
    )

    private val overlayFlow = combine(
        combine(formState, isSheetOpen, isJoinDialogOpen, joinCodeInput) { f, s, j, jc ->
            listOf(f, s, j, jc)
        },
        combine(joinError, isJoining, pendingDelete, snackbarMessage) { je, jg, pd, sb ->
            listOf(je, jg, pd, sb)
        },
        expiryRemindersFlow
    ) { first, second, expiryRems ->
        UiOverlays(
            form = first[0] as ContractFormState,
            sheetOpen = first[1] as Boolean,
            joinOpen = first[2] as Boolean,
            joinCode = first[3] as String,
            joinErr = second[0] as String?,
            joining = second[1] as Boolean,
            pendingDel = second[2] as ContractRecord?,
            snackbar = second[3] as String?,
            expiryReminders = expiryRems
        )
    }

    private data class CoreStreams(
        val contracts: ContractsStreamResult,
        val spaces: List<SharedSpace>,
        val profile: UserProfile?,
        val invites: List<InviteLookup>,
        val pendingMemos: List<PaymentMemo>,
        val bilateralReminders: List<SpacePaymentReminder>,
        val cachedSpaceDocs: List<SpaceDocument>,
        val cachedAttachments: List<Pair<String, ContractAttachment>>,
        val isOnline: Boolean
    )

    private val cachedOcrAndNetworkFlow = combine(
        cachedSpaceDocsFlow,
        cachedAttachmentsFlow,
        isOnlineFlow
    ) { docs, atts, online ->
        Triple(docs, atts, online)
    }

    private val coreStreamsFlow = combine(
        combine(contractsFlow, spacesFlow, profileFlow, incomingInvitesFlow) { c, s, p, i ->
            listOf(c, s, p, i)
        },
        pendingMemosFlow,
        bilateralRemindersFlow,
        cachedOcrAndNetworkFlow
    ) { first, memos, reminders, cacheTuple ->
        @Suppress("UNCHECKED_CAST")
        CoreStreams(
            contracts = first[0] as ContractsStreamResult,
            spaces = first[1] as List<SharedSpace>,
            profile = first[2] as UserProfile?,
            invites = first[3] as List<InviteLookup>,
            pendingMemos = memos,
            bilateralReminders = reminders,
            cachedSpaceDocs = cacheTuple.first,
            cachedAttachments = cacheTuple.second,
            isOnline = cacheTuple.third
        )
    }

    private data class SpaceFilterCriteria(
        val query: String,
        val filter: SharedSpaceFilter,
        val selectedDate: String?
    )

    private val spaceCriteriaFlow = combine(
        spaceSearchQuery,
        spaceFilter,
        spaceSelectedDate
    ) { q, f, d ->
        SpaceFilterCriteria(query = q, filter = f, selectedDate = d)
    }

    private data class HomeQueryCriteria(
        val query: String,
        val filter: ContractFilter,
        val category: DocumentCategory?,
        val tag: String?
    )

    private val homeQueryCriteriaFlow = combine(
        searchQuery,
        filter,
        selectedCategory,
        selectedTag
    ) { q, f, cat, tag ->
        HomeQueryCriteria(query = q, filter = f, category = cat, tag = tag)
    }

    val uiState: StateFlow<ContractsHomeUiState> = combine(
        coreStreamsFlow,
        homeQueryCriteriaFlow,
        spaceCriteriaFlow,
        overlayFlow
    ) { streams, queryCriteria, spaceCriteria, overlays ->
        val contractsRes = streams.contracts
        val spaces = streams.spaces
        val profile = streams.profile
        val query = queryCriteria.query
        val activeFilter = queryCriteria.filter
        val activeCategory = queryCriteria.category
        val activeTag = queryCriteria.tag?.trim()?.takeIf { it.isNotBlank() }

        val contracts = when (contractsRes) {
            is ContractsStreamResult.Success -> contractsRes.items
            else -> emptyList()
        }
        val joinedContractIds = contracts.map { it.id }.toSet()
        val pendingInvites = streams.invites.filterNot { it.contractId in joinedContractIds }

        val normalizedQuery = query.trim().lowercase()
        val attachmentsByContract = streams.cachedAttachments.groupBy({ it.first }, { it.second })
        val docsBySpace = streams.cachedSpaceDocs.groupBy { it.spaceId }
        val spaceById = spaces.associateBy { it.id }
        val contractById = contracts.associateBy { it.id }
        val contractOcrHints = mutableMapOf<String, String>()

        val allDocItems = buildList {
            streams.cachedSpaceDocs.forEach { doc ->
                val spaceTitle = spaceById[doc.spaceId]?.title?.takeIf { it.isNotBlank() } ?: "مساحة مشتركة"
                val snippet = if (normalizedQuery.isNotEmpty() && doc.extractedText?.lowercase()?.contains(normalizedQuery) == true) {
                    DocumentOcrHelper.buildSearchSnippet(doc.extractedText, query)
                } else {
                    null
                }
                add(
                    HomeCategorizedDocumentItem(
                        id = "space_doc_${doc.id}",
                        title = doc.title.ifBlank { doc.fileName },
                        fileName = doc.fileName,
                        mimeType = doc.mimeType,
                        category = doc.categoryEnum,
                        tags = doc.tags,
                        source = HomeDocumentSource.SPACE_DOCUMENT,
                        parentId = doc.spaceId,
                        parentLabel = spaceTitle,
                        uploaderName = doc.uploadedByName,
                        matchedSnippet = snippet
                    )
                )
            }
            streams.cachedAttachments.forEach { (contractId, att) ->
                val parentContract = contractById[contractId] ?: return@forEach
                val snippet = if (normalizedQuery.isNotEmpty() && att.extractedText?.lowercase()?.contains(normalizedQuery) == true) {
                    DocumentOcrHelper.buildSearchSnippet(att.extractedText, query)
                } else {
                    null
                }
                add(
                    HomeCategorizedDocumentItem(
                        id = "att_${att.id}",
                        title = att.fileName,
                        fileName = att.fileName,
                        mimeType = att.mimeType,
                        category = att.categoryEnum,
                        tags = att.tags,
                        source = HomeDocumentSource.CONTRACT_ATTACHMENT,
                        parentId = contractId,
                        parentLabel = parentContract.title,
                        uploaderName = att.uploadedByName,
                        matchedSnippet = snippet
                    )
                )
            }
        }

        val categoryCounts = DocumentCategory.entries.associateWith { cat ->
            contracts.count { it.effectiveCategoryEnum == cat } +
                allDocItems.count { it.category == cat }
        }
        val totalCategorizedCount = contracts.size + allDocItems.size

        val tagFrequency = linkedMapOf<String, Pair<String, Int>>()
        val recordTag: (String) -> Unit = { rawTag ->
            val clean = DocumentTagHelper.normalizeTag(rawTag)
            if (clean.isNotBlank()) {
                val key = clean.lowercase()
                val existing = tagFrequency[key]
                tagFrequency[key] = if (existing == null) clean to 1 else existing.first to (existing.second + 1)
            }
        }
        contracts.forEach { c -> c.tags.forEach(recordTag) }
        allDocItems.forEach { d -> d.tags.forEach(recordTag) }
        val availableTags = tagFrequency.values
            .sortedByDescending { it.second }
            .map { it.first }
            .take(16)

        val filtered = contracts.filter { item ->
            val matchesFilter = when (activeFilter) {
                ContractFilter.ALL -> true
                ContractFilter.DRAFT -> item.statusEnum == ContractStatus.DRAFT
                ContractFilter.PENDING_APPROVALS -> item.statusEnum == ContractStatus.PENDING_APPROVALS
                ContractFilter.SIGNED -> item.statusEnum == ContractStatus.SIGNED
                ContractFilter.COMPLETED -> item.statusEnum == ContractStatus.COMPLETED
            }
            val contractAtts = attachmentsByContract[item.id].orEmpty()
            val spaceDocsForContract = item.spaceId?.let { docsBySpace[it].orEmpty() }.orEmpty()

            val matchesCategory = if (activeCategory == null) {
                true
            } else {
                item.effectiveCategoryEnum == activeCategory ||
                    contractAtts.any { it.categoryEnum == activeCategory } ||
                    spaceDocsForContract.any { it.categoryEnum == activeCategory }
            }

            val matchesTag = if (activeTag == null) {
                true
            } else {
                item.tags.any { it.equals(activeTag, ignoreCase = true) } ||
                    contractAtts.any { att -> att.tags.any { it.equals(activeTag, ignoreCase = true) } } ||
                    spaceDocsForContract.any { doc -> doc.tags.any { it.equals(activeTag, ignoreCase = true) } }
            }

            val matchesSearch = if (normalizedQuery.isEmpty()) {
                true
            } else {
                val baseMatch = (
                    listOf(
                        item.title,
                        item.invitedPartyName,
                        item.creatorName,
                        item.inviteCode,
                        item.terms,
                        item.typeEnum.displayLabel,
                        item.effectiveCategoryEnum.displayLabel,
                        item.effectiveCategoryEnum.shortLabel
                    ) + item.tags
                    ).joinToString(" ").lowercase().contains(normalizedQuery)

                val matchedAtt = contractAtts.firstOrNull { att ->
                    att.fileName.lowercase().contains(normalizedQuery) ||
                        att.tags.any { it.lowercase().contains(normalizedQuery) } ||
                        att.categoryEnum.displayLabel.lowercase().contains(normalizedQuery) ||
                        att.extractedText?.lowercase()?.contains(normalizedQuery) == true
                }
                if (matchedAtt != null) {
                    val snippet = DocumentOcrHelper.buildSearchSnippet(matchedAtt.extractedText, query)
                    contractOcrHints[item.id] = if (!snippet.isNullOrBlank()) {
                        "داخل «${matchedAtt.fileName}»: $snippet"
                    } else {
                        "في المرفق: ${matchedAtt.fileName}"
                    }
                }
                val spaceDocHit = spaceDocsForContract.firstOrNull { doc ->
                    doc.tags.any { it.lowercase().contains(normalizedQuery) } ||
                        doc.extractedText?.lowercase()?.contains(normalizedQuery) == true
                }
                if (!contractOcrHints.containsKey(item.id) && spaceDocHit != null) {
                    val snippet = DocumentOcrHelper.buildSearchSnippet(spaceDocHit.extractedText, query)
                    if (!snippet.isNullOrBlank()) {
                        contractOcrHints[item.id] = "داخل مستند المساحة «${spaceDocHit.title.ifBlank { spaceDocHit.fileName }}»: $snippet"
                    }
                }

                baseMatch || matchedAtt != null || spaceDocHit != null
            }
            matchesFilter && matchesCategory && matchesTag && matchesSearch
        }

        val matchingCategorizedDocs = if (activeCategory == null && activeTag == null && normalizedQuery.isEmpty()) {
            emptyList()
        } else {
            allDocItems.filter { docItem ->
                val matchesCat = activeCategory == null || docItem.category == activeCategory
                val matchesT = activeTag == null || docItem.tags.any { it.equals(activeTag, ignoreCase = true) }
                val matchesQ = normalizedQuery.isEmpty() || (
                    listOf(
                        docItem.title,
                        docItem.fileName,
                        docItem.parentLabel,
                        docItem.uploaderName,
                        docItem.category.displayLabel,
                        docItem.category.shortLabel
                    ) + docItem.tags
                    ).joinToString(" ").lowercase().contains(normalizedQuery) ||
                    !docItem.matchedSnippet.isNullOrBlank()
                matchesCat && matchesT && matchesQ
            }
        }

        val today = LocalDate.now()
        val weekAgo = today.minusDays(7)
        val weekAhead = today.plusDays(7)
        val currentYearMonth = today.toString().substring(0, 7)
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val arabicMonthFormatter = SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("ar-EG"))
        val zone = ZoneId.systemDefault()
        val spaceQuery = spaceCriteria.query.trim().lowercase()
        val matchedHints = mutableMapOf<String, String>()
        val matchedSpaceDocHints = mutableMapOf<String, String>()

        val filteredSpaces = spaces.filter { space ->
            val partnerUid = space.partnerUidFor(currentUserId)
            val spaceContracts = contracts.filter { c ->
                c.spaceId == space.id ||
                    (partnerUid != null && c.memberUids.size == 2 && c.memberUids.contains(partnerUid))
            }
            val spaceDocs = docsBySpace[space.id].orEmpty()

            val spaceDates = listOfNotNull(space.updatedAt?.toDate(), space.createdAt?.toDate())
            val spaceIsoDates = spaceDates.map { isoFormatter.format(it) }
            val spaceArabicDates = spaceDates.map { arabicMonthFormatter.format(it) }

            val contractDates = spaceContracts.flatMap { c ->
                val list = mutableListOf<String>()
                c.dueDate?.takeIf { it.isNotBlank() }?.let {
                    list += it
                    val formatted = AgreementFormatters.formatDate(it)
                    if (formatted.isNotBlank()) list += formatted
                }
                c.createdAt?.toDate()?.let { d ->
                    list += isoFormatter.format(d)
                    list += arabicMonthFormatter.format(d)
                }
                c.updatedAt?.toDate()?.let { d ->
                    list += isoFormatter.format(d)
                    list += arabicMonthFormatter.format(d)
                }
                list
            }

            val matchesSpaceFilter = when (spaceCriteria.filter) {
                SharedSpaceFilter.ALL -> true
                SharedSpaceFilter.ACTIVE_CONTRACTS -> spaceContracts.any { it.statusEnum != ContractStatus.COMPLETED }
                SharedSpaceFilter.LAST_7_DAYS -> {
                    val spaceRecent = spaceDates.any { d ->
                        val ld = Instant.ofEpochMilli(d.time).atZone(zone).toLocalDate()
                        !ld.isBefore(weekAgo)
                    }
                    val contractRecent = spaceContracts.any { c ->
                        val dueRecent = c.dueDate?.takeIf { it.isNotBlank() }?.let { raw ->
                            runCatching { LocalDate.parse(raw) }.getOrNull()
                        }?.let { !it.isBefore(weekAgo) && !it.isAfter(weekAhead) } == true
                        val activityRecent = listOfNotNull(c.updatedAt?.toDate(), c.createdAt?.toDate()).any { d ->
                            val ld = Instant.ofEpochMilli(d.time).atZone(zone).toLocalDate()
                            !ld.isBefore(weekAgo)
                        }
                        dueRecent || activityRecent
                    }
                    spaceRecent || contractRecent
                }
                SharedSpaceFilter.THIS_MONTH -> {
                    (spaceIsoDates + contractDates).any { it.startsWith(currentYearMonth) }
                }
            }

            val selectedDate = spaceCriteria.selectedDate?.trim()?.takeIf { it.isNotBlank() }
            val matchesExactDate = if (selectedDate == null) {
                true
            } else {
                spaceIsoDates.any { it == selectedDate } ||
                    spaceContracts.any { c ->
                        c.dueDate == selectedDate ||
                            c.createdAt?.toDate()?.let { isoFormatter.format(it) == selectedDate } == true ||
                            c.updatedAt?.toDate()?.let { isoFormatter.format(it) == selectedDate } == true
                    }
            }

            val matchesSpaceQuery = if (spaceQuery.isEmpty()) {
                true
            } else {
                val directFields = (
                    listOf(space.title, space.lastContractTitle.orEmpty()) +
                        space.partyNames +
                        space.partyEmails +
                        spaceIsoDates +
                        spaceArabicDates
                    ).joinToString(" ").lowercase()

                val matchedContract = spaceContracts.firstOrNull { c ->
                    val cDates = listOfNotNull(
                        c.dueDate,
                        AgreementFormatters.formatDate(c.dueDate).takeIf { it.isNotBlank() },
                        c.createdAt?.toDate()?.let { isoFormatter.format(it) },
                        c.updatedAt?.toDate()?.let { isoFormatter.format(it) }
                    )
                    (listOf(
                        c.title,
                        c.creatorName,
                        c.invitedPartyName,
                        c.inviteCode,
                        c.typeEnum.displayLabel,
                        c.statusEnum.displayLabel
                    ) + cDates).joinToString(" ").lowercase().contains(spaceQuery)
                }

                val matchedDoc = spaceDocs.firstOrNull { d ->
                    d.title.lowercase().contains(spaceQuery) ||
                        d.fileName.lowercase().contains(spaceQuery) ||
                        d.extractedText?.lowercase()?.contains(spaceQuery) == true
                }
                if (matchedDoc != null) {
                    val snippet = DocumentOcrHelper.buildSearchSnippet(matchedDoc.extractedText, spaceCriteria.query)
                    val docLabel = matchedDoc.title.ifBlank { matchedDoc.fileName }
                    matchedSpaceDocHints[space.id] = if (!snippet.isNullOrBlank()) {
                        "في «$docLabel»: $snippet"
                    } else {
                        "مستند: $docLabel"
                    }
                }

                if (matchedContract != null) {
                    matchedHints[space.id] = matchedContract.title
                    true
                } else {
                    directFields.contains(spaceQuery) || matchedDoc != null
                }
            }

            matchesSpaceFilter && matchesExactDate && matchesSpaceQuery
        }

        val upcomingCount = contracts.count { item ->
            if (item.statusEnum == ContractStatus.COMPLETED) return@count false
            val delta = AgreementFormatters.dayDelta(item.dueDate)
            delta != null && delta <= 7L
        }
        val completedCount = contracts.count { it.statusEnum == ContractStatus.COMPLETED }

        ContractsHomeUiState(
            isLoading = contractsRes is ContractsStreamResult.Loading,
            isOfflineMode = !streams.isOnline,
            loadError = (contractsRes as? ContractsStreamResult.Error)?.message,
            userProfile = profile,
            spaces = spaces,
            filteredSpaces = filteredSpaces,
            spaceSearchQuery = spaceCriteria.query,
            spaceFilter = spaceCriteria.filter,
            spaceSelectedDate = spaceCriteria.selectedDate,
            spaceMatchedContractHint = matchedHints,
            spaceMatchedDocumentHint = matchedSpaceDocHints,
            contractMatchedOcrHint = contractOcrHints,
            incomingInvites = pendingInvites,
            allContracts = contracts,
            filteredContracts = filtered,
            searchQuery = query,
            filter = activeFilter,
            selectedCategory = activeCategory,
            selectedTag = activeTag,
            categoryCounts = categoryCounts,
            totalCategorizedCount = totalCategorizedCount,
            availableTags = availableTags,
            categorizedDocuments = matchingCategorizedDocs,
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
            snackbarMessage = overlays.snackbar,
            pendingPaymentMemos = streams.pendingMemos,
            bilateralPaymentReminders = streams.bilateralReminders,
            upcomingExpiryReminders = overlays.expiryReminders
                .filter { item ->
                    if (!item.isEnabled) return@filter false
                    val delta = AgreementFormatters.dayDelta(item.expiryDateIso) ?: return@filter false
                    delta >= -7L
                }
                .sortedBy { it.expiryDateIso }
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

    fun onCategorySelected(category: DocumentCategory?) {
        selectedCategory.value = category
    }

    fun onTagSelected(tag: String?) {
        selectedTag.value = tag?.let { DocumentTagHelper.normalizeTag(it) }?.takeIf { it.isNotBlank() }
    }

    fun clearCategoryFilters() {
        selectedCategory.value = null
        selectedTag.value = null
    }

    fun onSpaceSearchQueryChange(query: String) {
        spaceSearchQuery.value = query
    }

    fun onSpaceFilterSelected(selected: SharedSpaceFilter) {
        spaceFilter.value = selected
    }

    fun onSpaceDateSelected(isoDate: String?) {
        spaceSelectedDate.value = isoDate?.takeIf { it.isNotBlank() }
    }

    fun clearSpaceFilters() {
        spaceSearchQuery.value = ""
        spaceFilter.value = SharedSpaceFilter.ALL
        spaceSelectedDate.value = null
    }

    fun openNewForm(openSheet: Boolean, defaultRequireFreshApproval: Boolean = false) {
        val defaultType = ContractType.PROMISSORY_NOTE
        formState.value = ContractFormState(
            contractType = defaultType,
            terms = defaultType.defaultTermsTemplate,
            requireFreshApproval = defaultRequireFreshApproval,
            category = DocumentCategory.fromContractType(defaultType)
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun openNewFormForSpace(
        space: SharedSpace,
        openSheet: Boolean = true,
        defaultRequireFreshApproval: Boolean = false
    ) {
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
            terms = defaultType.defaultTermsTemplate,
            requireFreshApproval = defaultRequireFreshApproval,
            category = DocumentCategory.fromContractType(defaultType)
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun openEditForm(contract: ContractRecord, openSheet: Boolean) {
        if (contract.statusEnum.isLockedForEdits) {
            snackbarMessage.value = "هذا العقد مقفل بعد اكتمال التوقيع — يمكنك إنشاء ملحق جديد للحفاظ على التوقيعات السابقة."
            return
        }
        if (contract.signatureCount > 0L) {
            snackbarMessage.value = "تنبيه: تعديل البنود قبل اكتمال جميع التوقيعات سينشئ إصدارًا جديدًا ويحتفظ بالتوقيعات السابقة كأرشيف فقط."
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
            requireFreshApproval = contract.requireFreshApproval,
            category = contract.effectiveCategoryEnum,
            categoryExplicitlyChosen = !contract.category.isNullOrBlank(),
            tags = contract.tags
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
                terms = if (shouldApplyTemplate) type.defaultTermsTemplate else current.terms,
                category = if (!current.categoryExplicitlyChosen) {
                    DocumentCategory.fromContractType(type)
                } else {
                    current.category
                }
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

    fun updateFormRequireFreshApproval(required: Boolean) {
        formState.update { it.copy(requireFreshApproval = required) }
    }

    fun updateFormCategory(category: DocumentCategory) {
        formState.update { it.copy(category = category, categoryExplicitlyChosen = true) }
    }

    fun updateFormTags(tags: List<String>) {
        formState.update { it.copy(tags = DocumentTagHelper.normalizeTags(tags)) }
    }

    fun updateContractCategorization(
        contract: ContractRecord,
        category: DocumentCategory,
        tags: List<String>
    ) {
        viewModelScope.launch {
            val res = repository.updateContractCategorization(contract, category, tags)
            snackbarMessage.value = if (res.isSuccess) {
                "تم تحديث تصنيف «${contract.title}» إلى ${category.displayLabel} ✓"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "تعذر تحديث التصنيف والوسوم."
            }
        }
    }

    fun applyExtractedMetadata(metadata: com.example.util.ExtractedContractMetadata) {
        formState.update { current ->
            val nextType = metadata.suggestedType ?: current.contractType
            val resolvedTitle = metadata.suggestedTitle?.takeIf { it.isNotBlank() } ?: current.title
            val isDefaultOrBlankTerms = current.terms.isBlank() ||
                ContractType.entries.any { it.defaultTermsTemplate == current.terms }
            val nextTerms = if (isDefaultOrBlankTerms) {
                metadata.suggestedTermsSnippet?.takeIf { it.isNotBlank() }
                    ?: nextType.defaultTermsTemplate.takeIf { it.isNotBlank() }
                    ?: current.terms
            } else {
                current.terms
            }
            val suggestedCategory = DocumentTagHelper.suggestCategory(
                title = resolvedTitle,
                extractedText = metadata.rawText,
                contractType = nextType
            )
            val resolvedCategory = if (current.categoryExplicitlyChosen) {
                current.effectiveCategory
            } else {
                suggestedCategory
            }
            val suggestedTags = if (current.tags.isEmpty()) {
                DocumentTagHelper.suggestTags(
                    category = resolvedCategory,
                    title = resolvedTitle,
                    extractedText = metadata.rawText
                )
            } else {
                current.tags
            }
            current.copy(
                contractType = nextType,
                title = resolvedTitle,
                invitedPartyName = metadata.partyName?.takeIf { it.isNotBlank() } ?: current.invitedPartyName,
                invitedPartyContact = metadata.partyContact?.takeIf { it.isNotBlank() } ?: current.invitedPartyContact,
                dueDate = metadata.dueDateIso?.takeIf { it.isNotBlank() } ?: current.dueDate,
                amountText = metadata.amountText?.takeIf { it.isNotBlank() } ?: current.amountText,
                terms = nextTerms,
                category = resolvedCategory,
                tags = suggestedTags,
                ocrAutofillSummary = metadata.buildSummaryArabic(),
                errorMessage = null
            )
        }
        snackbarMessage.value = metadata.buildSummaryArabic()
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
            val chosenCategory = current.effectiveCategory
            val chosenTags = DocumentTagHelper.normalizeTags(current.tags)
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
                    requireFreshApproval = current.requireFreshApproval,
                    category = chosenCategory,
                    tags = chosenTags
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
                    requireFreshApproval = current.requireFreshApproval,
                    spaceId = current.targetSpaceId,
                    partnerUid = current.targetPartnerUid,
                    category = chosenCategory,
                    tags = chosenTags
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
        if (!code.matches(Regex("^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{24}$"))) {
            joinError.value = "أدخل كود الدعوة الجديد المكوّن من 24 حرفًا؛ اطلب دعوة جديدة إذا كان الكود قديمًا."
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

    fun joinByInviteCodeDirect(rawCode: String, onJoined: (String) -> Unit) {
        if (rawCode.isBlank()) return
        isJoining.value = true
        viewModelScope.launch {
            val res = repository.joinContractByInviteCode(rawCode)
            isJoining.value = false
            if (res.isSuccess) {
                snackbarMessage.value = "تم الانضمام للعقد وإنشاء المساحة المشتركة بينكما."
                res.getOrNull()?.let(onJoined)
            } else {
                snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "تعذر الانضمام للدعوة."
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

    private val dispatchedAutoReminderIds = mutableSetOf<String>()

    fun checkDueReminders(
        context: Context,
        leadDays: Int = 3,
        autoRemindersEnabled: Boolean = true
    ) {
        if (!autoRemindersEnabled) return
        val state = uiState.value
        val candidates = ReminderHelper.checkAndPostDueReminders(
            context = context,
            contracts = state.allContracts,
            paymentMemos = state.pendingPaymentMemos,
            leadDays = leadDays
        )
        if (candidates.isEmpty() || state.spaces.isEmpty()) return

        val existingIds = state.bilateralPaymentReminders.map { it.id }.toSet()
        val spaceById = state.spaces.associateBy { it.id }

        viewModelScope.launch {
            candidates.forEach { cand ->
                if (cand.reminderDocId in existingIds || !dispatchedAutoReminderIds.add(cand.reminderDocId)) {
                    return@forEach
                }
                val space = spaceById[cand.spaceId] ?: return@forEach
                repository.sendBilateralPaymentReminder(
                    spaceId = space.id,
                    memberUids = space.memberUids,
                    contractId = cand.contractId,
                    contractTitle = cand.title,
                    dueDate = cand.dueDate,
                    amount = cand.amount,
                    currency = cand.currency,
                    message = cand.message,
                    reminderType = "AUTO_DUE",
                    deterministicDocId = cand.reminderDocId
                )
            }
        }
    }

    fun checkBilateralPaymentReminders(context: Context) {
        val reminders = uiState.value.bilateralPaymentReminders
        if (reminders.isNotEmpty()) {
            ReminderHelper.notifyBilateralPaymentReminders(context, reminders, currentUserId)
        }
    }

    fun checkIncomingInviteNotifications(context: Context) {
        val invites = uiState.value.incomingInvites
        if (invites.isNotEmpty()) {
            ReminderHelper.notifyIncomingInvites(context, invites)
        }
    }

    fun checkContractExpiryReminders(context: Context) {
        val repo = expiryReminderRepository ?: return
        val reminders = repo.reminders.value
        if (reminders.isNotEmpty()) {
            ReminderHelper.checkAndPostExpiryReminders(context, reminders) { id, dateIso ->
                repo.markNotified(id, dateIso)
            }
        }
    }

    class Factory(
        private val currentUserId: String,
        private val repository: ContractRepository,
        private val networkMonitor: NetworkMonitor? = null,
        private val expiryReminderRepository: ExpiryReminderRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ContractsViewModel(
                currentUserId = currentUserId,
                repository = repository,
                networkMonitor = networkMonitor,
                expiryReminderRepository = expiryReminderRepository
            ) as T
        }
    }
}
