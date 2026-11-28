package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AgreementCategory
import com.example.data.AgreementEntity
import com.example.data.AgreementRepository
import com.example.notifications.ReminderHelper
import com.example.util.AgreementFormatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class AgreementFilter {
    ALL,
    ACTIVE,
    COMPLETED
}

data class AgreementFormState(
    val editingId: String? = null,
    val title: String = "",
    val person: String = "",
    val category: AgreementCategory = AgreementCategory.GENERAL,
    val details: String = "",
    val dueDate: String = "",
    val amountText: String = "",
    val errorMessage: String? = null
) {
    val isEditing: Boolean get() = editingId != null
}

data class AgreementsUiState(
    val allCount: Int = 0,
    val upcomingCount: Int = 0,
    val completedCount: Int = 0,
    val filteredAgreements: List<AgreementEntity> = emptyList(),
    val hasAnyAgreements: Boolean = false,
    val searchQuery: String = "",
    val filter: AgreementFilter = AgreementFilter.ALL,
    val formState: AgreementFormState = AgreementFormState(),
    val isSheetOpen: Boolean = false,
    val pendingDelete: AgreementEntity? = null,
    val snackbarMessage: String? = null
)

class AgreementsViewModel(
    private val repository: AgreementRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(AgreementFilter.ALL)
    private val formState = MutableStateFlow(AgreementFormState())
    private val isSheetOpen = MutableStateFlow(false)
    private val pendingDelete = MutableStateFlow<AgreementEntity?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private var cachedAgreements: List<AgreementEntity> = emptyList()

    private data class UiControlState(
        val query: String,
        val filter: AgreementFilter,
        val form: AgreementFormState,
        val sheetOpen: Boolean,
        val deleteTarget: AgreementEntity?,
        val snackbar: String?
    )

    private val controlsFlow = combine(
        searchQuery,
        activeFilter,
        formState,
        isSheetOpen,
        pendingDelete
    ) { query, filter, form, sheetOpen, deleteTarget ->
        UiControlState(
            query = query,
            filter = filter,
            form = form,
            sheetOpen = sheetOpen,
            deleteTarget = deleteTarget,
            snackbar = null
        )
    }.combine(snackbarMessage) { controls, snackbar ->
        controls.copy(snackbar = snackbar)
    }

    val uiState: StateFlow<AgreementsUiState> = combine(
        repository.allAgreements,
        controlsFlow
    ) { agreements, controls ->
        cachedAgreements = agreements
        val arabicLocale = Locale.forLanguageTag("ar")
        val trimmedQuery = controls.query.trim().lowercase(arabicLocale)

        val filtered = agreements
            .filter { item ->
                val matchesFilter = when (controls.filter) {
                    AgreementFilter.ALL -> true
                    AgreementFilter.ACTIVE -> !item.completed
                    AgreementFilter.COMPLETED -> item.completed
                }
                val searchable = "${item.title} ${item.person} ${item.details} ${item.category}"
                    .lowercase(arabicLocale)
                matchesFilter && (trimmedQuery.isEmpty() || searchable.contains(trimmedQuery))
            }
            .sortedWith(
                compareBy<AgreementEntity> { it.completed }
                    .thenBy { it.dueDate?.takeIf { d -> d.isNotBlank() } ?: "9999" }
                    .thenByDescending { it.updatedAt }
            )

        val completedCount = agreements.count { it.completed }
        val upcomingCount = agreements.count { item ->
            if (item.completed) return@count false
            val delta = AgreementFormatters.dayDelta(item.dueDate)
            delta != null && delta in 0L..7L
        }

        AgreementsUiState(
            allCount = agreements.size,
            upcomingCount = upcomingCount,
            completedCount = completedCount,
            filteredAgreements = filtered,
            hasAnyAgreements = agreements.isNotEmpty(),
            searchQuery = controls.query,
            filter = controls.filter,
            formState = controls.form,
            isSheetOpen = controls.sheetOpen,
            pendingDelete = controls.deleteTarget,
            snackbarMessage = controls.snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AgreementsUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: AgreementFilter) {
        activeFilter.value = filter
    }

    fun openNewForm(openSheet: Boolean = true) {
        formState.value = AgreementFormState()
        if (openSheet) isSheetOpen.value = true
    }

    fun openEditForm(item: AgreementEntity, openSheet: Boolean = true) {
        formState.value = AgreementFormState(
            editingId = item.id,
            title = item.title,
            person = item.person,
            category = AgreementCategory.fromStored(item.category),
            details = item.details,
            dueDate = item.dueDate.orEmpty(),
            amountText = item.amount?.let { raw ->
                if (raw % 1.0 == 0.0) raw.toLong().toString() else raw.toString()
            }.orEmpty(),
            errorMessage = null
        )
        if (openSheet) isSheetOpen.value = true
    }

    fun closeForm() {
        isSheetOpen.value = false
        formState.value = AgreementFormState()
    }

    fun cancelEditInline() {
        formState.value = AgreementFormState()
    }

    fun updateFormTitle(value: String) {
        formState.update { it.copy(title = value.take(90), errorMessage = null) }
    }

    fun updateFormPerson(value: String) {
        formState.update { it.copy(person = value.take(60)) }
    }

    fun updateFormCategory(category: AgreementCategory) {
        formState.update { it.copy(category = category) }
    }

    fun updateFormDetails(value: String) {
        formState.update { it.copy(details = value.take(600)) }
    }

    fun updateFormDueDate(dateIso: String) {
        formState.update { it.copy(dueDate = dateIso) }
    }

    fun updateFormAmount(value: String) {
        formState.update { it.copy(amountText = value, errorMessage = null) }
    }

    fun submitForm() {
        val current = formState.value
        val cleanTitle = current.title.trim()
        if (cleanTitle.isEmpty()) {
            formState.update { it.copy(errorMessage = "اكتب عنوان الاتفاق الأول.") }
            return
        }

        val amountNormalized = current.amountText.trim()
            .replace('٫', '.')
            .replace(',', '.')
        val parsedAmount: Double? = if (amountNormalized.isEmpty()) {
            null
        } else {
            val number = amountNormalized.toDoubleOrNull()
            if (number == null || number < 0.0) {
                formState.update { it.copy(errorMessage = "المبلغ لازم يكون صفر أو أكتر.") }
                return
            }
            number
        }

        val now = System.currentTimeMillis()
        val existing = current.editingId?.let { id ->
            cachedAgreements.firstOrNull { it.id == id }
        }

        val entity = AgreementEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            title = cleanTitle,
            person = current.person.trim(),
            category = current.category.storedValue,
            details = current.details.trim(),
            dueDate = current.dueDate.trim().takeIf { it.isNotEmpty() },
            amount = parsedAmount,
            completed = existing?.completed ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        viewModelScope.launch {
            repository.save(entity)
            formState.value = AgreementFormState()
            isSheetOpen.value = false
            snackbarMessage.value = if (existing != null) "تم تحديث الاتفاق ✓" else "اتحفظ الاتفاق ✓"
        }
    }

    fun toggleCompleted(item: AgreementEntity) {
        val nextCompleted = !item.completed
        viewModelScope.launch {
            repository.save(
                item.copy(
                    completed = nextCompleted,
                    updatedAt = System.currentTimeMillis()
                )
            )
            snackbarMessage.value = if (nextCompleted) {
                "اتسجل الاتفاق كمكتمل ✓"
            } else {
                "رجّعنا الاتفاق للمتابعة"
            }
        }
    }

    fun requestDelete(item: AgreementEntity) {
        pendingDelete.value = item
    }

    fun dismissDelete() {
        pendingDelete.value = null
    }

    fun confirmDelete() {
        val target = pendingDelete.value ?: return
        pendingDelete.value = null
        viewModelScope.launch {
            repository.deleteById(target.id)
            if (formState.value.editingId == target.id) {
                formState.value = AgreementFormState()
            }
            snackbarMessage.value = "تم حذف الاتفاق"
        }
    }

    fun showMessage(message: String) {
        snackbarMessage.value = message
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    fun checkDueReminders(context: Context) {
        viewModelScope.launch {
            ReminderHelper.checkAndPostDueReminders(context.applicationContext, repository)
        }
    }

    class Factory(private val repository: AgreementRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AgreementsViewModel(repository) as T
        }
    }
}
