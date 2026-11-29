package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ContractStatus
import com.example.data.SharedSpace
import com.example.ui.ContractsHomeUiState
import com.example.ui.ContractsViewModel
import com.example.ui.components.ContractCard
import com.example.ui.components.ContractFormContent
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardWhite
import com.example.ui.theme.GreenDark
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.GreenTintBadge
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.PaperBackground
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedSpaceScreen(
    spaceId: String,
    currentUserId: String,
    uiState: ContractsHomeUiState,
    viewModel: ContractsViewModel,
    onOpenContractDetail: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val space: SharedSpace? = uiState.spaces.firstOrNull { it.id == spaceId }
    val partnerUid = space?.partnerUidFor(currentUserId)

    val spaceContracts = remember(uiState.allContracts, spaceId, partnerUid) {
        uiState.allContracts.filter { c ->
            c.spaceId == spaceId ||
                (partnerUid != null && c.memberUids.size == 2 && c.memberUids.contains(partnerUid))
        }
    }

    val activeCount = spaceContracts.count { it.statusEnum != ContractStatus.COMPLETED }
    val completedCount = spaceContracts.count { it.statusEnum == ContractStatus.COMPLETED }

    Scaffold(
        containerColor = PaperBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PaperBackground,
                    titleContentColor = InkPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("space_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = InkPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = space?.title ?: "المساحة المشتركة",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1
                    )
                }
            )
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
                    .widthIn(max = 860.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CardWhite,
                        border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(GreenTintBadge),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Groups,
                                        contentDescription = null,
                                        tint = GreenPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = space?.title ?: "مساحة مشتركة بين الطرفين",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "تجمع كافة العقود والكمبيالات السابقة والمستقبلية بينكما",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 12.sp,
                                        color = InkMuted
                                    )
                                }
                            }

                            if (space != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    space.partyNames.forEachIndexed { idx, name ->
                                        val email = space.partyEmails.getOrNull(idx).orEmpty()
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = SoftSurface,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(
                                                    text = name,
                                                    fontFamily = TajawalFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = InkPrimary,
                                                    maxLines = 1
                                                )
                                                if (email.isNotBlank()) {
                                                    Text(
                                                        text = email,
                                                        fontFamily = TajawalFontFamily,
                                                        fontSize = 10.sp,
                                                        color = InkMuted,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = GreenTintBadge,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudDone,
                                            contentDescription = null,
                                            tint = GreenDark,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "النشطة: $activeCount · المكتملة: $completedCount",
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = GreenDark
                                        )
                                    }
                                }
                            }

                            if (space != null) {
                                Button(
                                    onClick = { viewModel.openNewFormForSpace(space, openSheet = true) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GreenPrimary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(13.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("space_new_contract_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "عقد جديد بينكما في هذه المساحة",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "سجل العقود المشتركة (${spaceContracts.size})",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }

                if (spaceContracts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CardWhite,
                            border = BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "لا توجد عقود مسجلة في هذه المساحة بعد.",
                                fontFamily = TajawalFontFamily,
                                fontSize = 13.sp,
                                color = InkMuted,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(spaceContracts, key = { it.id }) { contract ->
                        ContractCard(
                            contract = contract,
                            currentUserId = currentUserId,
                            onOpenDetail = { onOpenContractDetail(contract.id) },
                            onShareInvite = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, AgreementFormatters.buildInviteShareText(contract))
                                }
                                context.startActivity(
                                    Intent.createChooser(intent, context.getString(R.string.action_share))
                                )
                            },
                            onEditDraft = { viewModel.openEditForm(contract, openSheet = true) },
                            onDeleteDraft = { viewModel.requestDeleteDraft(contract) }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (uiState.isSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::closeForm,
            sheetState = sheetState,
            containerColor = CardWhite,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            ContractFormContent(
                formState = uiState.formState,
                showCancelAlways = true,
                onTypeChange = viewModel::updateFormType,
                onTitleChange = viewModel::updateFormTitle,
                onPartyNameChange = viewModel::updateFormPartyName,
                onPartyContactChange = viewModel::updateFormPartyContact,
                onTermsChange = viewModel::updateFormTerms,
                onDueDateChange = viewModel::updateFormDueDate,
                onAmountChange = viewModel::updateFormAmount,
                onRequirePhoneChange = viewModel::updateFormRequirePhone,
                onSubmit = { sendForApproval ->
                    viewModel.submitForm(sendForApproval) { createdId ->
                        onOpenContractDetail(createdId)
                    }
                },
                onCancel = viewModel::closeForm,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            )
        }
    }
}
