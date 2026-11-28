package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AgreementEntity
import com.example.ui.AgreementFilter
import com.example.ui.AgreementsUiState
import com.example.ui.AgreementsViewModel
import com.example.ui.components.AgreementCard
import com.example.ui.components.AgreementFormContent
import com.example.ui.components.BrandLogo
import com.example.ui.components.HeroSection
import com.example.ui.components.StatsRow
import com.example.ui.components.TopBar
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DashedBorder
import com.example.ui.theme.FilterTrackBg
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.HeartCoral
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.ui.theme.ToastDarkBg
import com.example.util.AgreementFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: AgreementsUiState,
    viewModel: AgreementsViewModel,
    remindersEnabled: Boolean,
    onRequestReminders: () -> Unit,
    onOpenVerificationDemo: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableWidth = maxWidth
        val isTwoPane = availableWidth >= 780.dp
        val isCompact = availableWidth < 600.dp

        Scaffold(
            containerColor = PaperBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        containerColor = ToastDarkBg,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = data.visuals.message,
                            fontFamily = TajawalFontFamily,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            floatingActionButton = {
                if (!isTwoPane) {
                    FloatingActionButton(
                        onClick = { viewModel.openNewForm(openSheet = true) },
                        containerColor = GreenPrimary,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("fab_new_agreement")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.hero_cta)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 1140.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = if (isCompact) 16.dp else 28.dp,
                        vertical = 4.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        TopBar(
                            showLocalLabel = !isCompact || availableWidth >= 360.dp,
                            remindersEnabled = remindersEnabled,
                            onReminderClick = onRequestReminders,
                            onVerificationDemoClick = onOpenVerificationDemo
                        )
                    }

                    item {
                        HeroSection(
                            onNewAgreementClick = {
                                viewModel.openNewForm(openSheet = !isTwoPane)
                            }
                        )
                    }

                    item {
                        StatsRow(
                            totalCount = uiState.allCount,
                            upcomingCount = uiState.upcomingCount,
                            completedCount = uiState.completedCount,
                            compact = isCompact
                        )
                    }

                    if (isTwoPane) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1.32f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    WorkspaceHeader(
                                        filteredCount = uiState.filteredAgreements.size,
                                        searchQuery = uiState.searchQuery,
                                        activeFilter = uiState.filter,
                                        compact = false,
                                        onSearchChange = viewModel::onSearchQueryChange,
                                        onFilterSelected = viewModel::onFilterSelected
                                    )

                                    AgreementListContent(
                                        uiState = uiState,
                                        onNewAgreementClick = {
                                            viewModel.openNewForm(openSheet = false)
                                        },
                                        onShare = { item ->
                                            shareAgreement(context, item)
                                        },
                                        onEdit = { item ->
                                            viewModel.openEditForm(item, openSheet = false)
                                        },
                                        onToggleComplete = viewModel::toggleCompleted,
                                        onDelete = viewModel::requestDelete
                                    )
                                }

                                Surface(
                                    modifier = Modifier.weight(0.92f),
                                    shape = RoundedCornerShape(18.dp),
                                    color = CardWhite,
                                    border = BorderStroke(1.dp, CardBorder),
                                    shadowElevation = 2.dp
                                ) {
                                    AgreementFormContent(
                                        formState = uiState.formState,
                                        showCancelAlways = false,
                                        onTitleChange = viewModel::updateFormTitle,
                                        onPersonChange = viewModel::updateFormPerson,
                                        onCategoryChange = viewModel::updateFormCategory,
                                        onDetailsChange = viewModel::updateFormDetails,
                                        onDueDateChange = viewModel::updateFormDueDate,
                                        onAmountChange = viewModel::updateFormAmount,
                                        onSubmit = viewModel::submitForm,
                                        onCancel = viewModel::cancelEditInline,
                                        modifier = Modifier.padding(22.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            WorkspaceHeader(
                                filteredCount = uiState.filteredAgreements.size,
                                searchQuery = uiState.searchQuery,
                                activeFilter = uiState.filter,
                                compact = isCompact,
                                onSearchChange = viewModel::onSearchQueryChange,
                                onFilterSelected = viewModel::onFilterSelected
                            )
                        }

                        if (!uiState.hasAnyAgreements) {
                            item {
                                EmptyAgreementsCard(
                                    onNewAgreementClick = {
                                        viewModel.openNewForm(openSheet = true)
                                    }
                                )
                            }
                        } else if (uiState.filteredAgreements.isEmpty()) {
                            item { NoResultsCard() }
                        } else {
                            items(
                                items = uiState.filteredAgreements,
                                key = { it.id }
                            ) { item ->
                                AgreementCard(
                                    agreement = item,
                                    onShare = { shareAgreement(context, item) },
                                    onEdit = { viewModel.openEditForm(item, openSheet = true) },
                                    onToggleComplete = { viewModel.toggleCompleted(item) },
                                    onDelete = { viewModel.requestDelete(item) }
                                )
                            }
                        }
                    }

                    item {
                        DisclaimerBanner()
                    }

                    item {
                        AppFooter(onOpenVerificationDemo = onOpenVerificationDemo)
                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        }

        if (!isTwoPane && uiState.isSheetOpen) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = viewModel::closeForm,
                sheetState = sheetState,
                containerColor = CardWhite,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            ) {
                AgreementFormContent(
                    formState = uiState.formState,
                    showCancelAlways = true,
                    onTitleChange = viewModel::updateFormTitle,
                    onPersonChange = viewModel::updateFormPerson,
                    onCategoryChange = viewModel::updateFormCategory,
                    onDetailsChange = viewModel::updateFormDetails,
                    onDueDateChange = viewModel::updateFormDueDate,
                    onAmountChange = viewModel::updateFormAmount,
                    onSubmit = viewModel::submitForm,
                    onCancel = viewModel::closeForm,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp)
                )
            }
        }
    }

    uiState.pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            containerColor = CardWhite,
            title = {
                Text(
                    text = stringResource(R.string.delete_dialog_title),
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
            },
            text = {
                Text(
                    text = "متأكد إنك عايز تحذف «${target.title}»؟",
                    fontFamily = TajawalFontFamily,
                    color = InkMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDelete,
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.delete_dialog_confirm),
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = OverdueColor
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissDelete,
                    modifier = Modifier.testTag("cancel_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.delete_dialog_cancel),
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        )
    }
}

@Composable
private fun WorkspaceHeader(
    filteredCount: Int,
    searchQuery: String,
    activeFilter: AgreementFilter,
    compact: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelected: (AgreementFilter) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = stringResource(R.string.section_eyebrow),
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkSubtle
                )
                Text(
                    text = stringResource(R.string.section_title),
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 23.sp else 26.sp,
                    color = InkPrimary
                )
            }
            Text(
                text = if (filteredCount == 1) "1 اتفاق" else "$filteredCount اتفاقات",
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                color = InkMuted,
                modifier = Modifier.testTag("list_count")
            )
        }

        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchBox(
                    query = searchQuery,
                    onQueryChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth()
                )
                FilterTabs(
                    activeFilter = activeFilter,
                    onFilterSelected = onFilterSelected,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchBox(
                    query = searchQuery,
                    onQueryChange = onSearchChange,
                    modifier = Modifier.weight(1f)
                )
                FilterTabs(
                    activeFilter = activeFilter,
                    onFilterSelected = onFilterSelected
                )
            }
        }
    }
}

@Composable
private fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = stringResource(R.string.search_placeholder),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkPlaceholder
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.search_cd),
                tint = Color(0xFF8F9388),
                modifier = Modifier.size(20.dp)
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(11.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = CardWhite,
            unfocusedContainerColor = CardWhite,
            focusedBorderColor = Color(0xFF9BB38C),
            unfocusedBorderColor = BorderLine,
            focusedTextColor = InkPrimary,
            unfocusedTextColor = InkPrimary
        ),
        modifier = modifier.testTag("search_input")
    )
}

@Composable
private fun FilterTabs(
    activeFilter: AgreementFilter,
    onFilterSelected: (AgreementFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(FilterTrackBg)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val tabs = listOf(
            AgreementFilter.ALL to stringResource(R.string.filter_all),
            AgreementFilter.ACTIVE to stringResource(R.string.filter_active),
            AgreementFilter.COMPLETED to stringResource(R.string.filter_completed)
        )
        tabs.forEach { (filter, label) ->
            val selected = filter == activeFilter
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) CardWhite else Color.Transparent)
                    .clickable { onFilterSelected(filter) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("filter_${filter.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = TajawalFontFamily,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (selected) InkPrimary else InkMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AgreementListContent(
    uiState: AgreementsUiState,
    onNewAgreementClick: () -> Unit,
    onShare: (AgreementEntity) -> Unit,
    onEdit: (AgreementEntity) -> Unit,
    onToggleComplete: (AgreementEntity) -> Unit,
    onDelete: (AgreementEntity) -> Unit
) {
    if (!uiState.hasAnyAgreements) {
        EmptyAgreementsCard(onNewAgreementClick = onNewAgreementClick)
    } else if (uiState.filteredAgreements.isEmpty()) {
        NoResultsCard()
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            uiState.filteredAgreements.forEach { item ->
                AgreementCard(
                    agreement = item,
                    onShare = { onShare(item) },
                    onEdit = { onEdit(item) },
                    onToggleComplete = { onToggleComplete(item) },
                    onDelete = { onDelete(item) }
                )
            }
        }
    }
}

@Composable
private fun EmptyAgreementsCard(
    onNewAgreementClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("empty_state"),
        shape = RoundedCornerShape(15.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, DashedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = null,
                tint = GreenPrimary,
                modifier = Modifier.size(38.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.empty_title),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = InkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.empty_subtitle),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                onClick = onNewAgreementClick,
                modifier = Modifier.testTag("empty_state_cta")
            ) {
                Text(
                    text = "＋ ${stringResource(R.string.empty_cta)}",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = GreenPrimary
                )
            }
        }
    }
}

@Composable
private fun NoResultsCard() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("no_results_state"),
        shape = RoundedCornerShape(15.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, DashedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.no_results_title),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = InkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.no_results_subtitle),
                fontFamily = TajawalFontFamily,
                fontSize = 13.sp,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DisclaimerBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(11.dp),
        color = SoftSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = Color(0xFF8A9B71),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF55584F),
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    ) {
                        append(stringResource(R.string.disclaimer_prefix))
                        append(" ")
                    }
                    withStyle(
                        SpanStyle(
                            color = InkMuted,
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    ) {
                        append(stringResource(R.string.disclaimer_body))
                    }
                }
            )
        }
    }
}

@Composable
private fun AppFooter(onOpenVerificationDemo: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = InkPrimary.copy(alpha = 0.07f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandLogo(markSize = 25.dp, fontSize = 16)
            Text(
                text = stringResource(R.string.footer_tagline),
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = Color(0xFF92958C)
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF92958C),
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp
                        )
                    ) {
                        append("صُنع بحُب ")
                    }
                    withStyle(
                        SpanStyle(
                            color = HeartCoral,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    ) {
                        append("♥")
                    }
                }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        TextButton(
            onClick = onOpenVerificationDemo,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(
                text = stringResource(R.string.verification_demo_link),
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = GreenPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun shareAgreement(context: android.content.Context, item: AgreementEntity) {
    val summary = AgreementFormatters.buildShareText(item)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, summary)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
}
