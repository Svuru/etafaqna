package com.example.ui.components

import com.example.ui.theme.LocalAppPalette
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ContractType
import com.example.data.DocumentCategory
import com.example.ui.ContractFormState
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardWhite
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.SoftSurface
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters
import com.example.util.DocumentOcrHelper
import com.example.util.ExtractedContractMetadata
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractFormContent(
    formState: ContractFormState,
    showCancelAlways: Boolean,
    onTypeChange: (ContractType) -> Unit,
    onTitleChange: (String) -> Unit,
    onPartyNameChange: (String) -> Unit,
    onPartyContactChange: (String) -> Unit,
    onTermsChange: (String) -> Unit,
    onDueDateChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onRequireFreshApprovalChange: (Boolean) -> Unit,
    onCategorySelected: (DocumentCategory) -> Unit = {},
    onTagsChanged: (List<String>) -> Unit = {},
    onApplyExtractedMetadata: ((ExtractedContractMetadata) -> Unit)? = null,
    onSubmit: (sendForApproval: Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showOcrPrefillScanner by remember { mutableStateOf(false) }
    var isExtractingOcr by remember { mutableStateOf(false) }
    var ocrEmptyNotice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val ocrScope = rememberCoroutineScope()

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = FieldBg,
        unfocusedContainerColor = FieldBg,
        focusedBorderColor = Color(0xFF9BB38C),
        unfocusedBorderColor = Color(0xFFE8E9E2),
        focusedTextColor = InkPrimary,
        unfocusedTextColor = InkPrimary,
        cursorColor = LocalAppPalette.current.primaryDark
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(LocalAppPalette.current.softSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = LocalAppPalette.current.primaryDark,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = if (formState.isEditing) "تفاصيل الاتفاق" else stringResource(R.string.form_eyebrow),
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = LocalAppPalette.current.primaryDark
                )
                Text(
                    text = if (formState.isEditing) {
                        stringResource(R.string.form_title_edit)
                    } else {
                        stringResource(R.string.form_title_new)
                    },
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 23.sp,
                    color = InkPrimary
                )
            }
        }

        if (formState.isInSharedSpace) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LocalAppPalette.current.primaryTint,
                border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "سيُضاف العقد مباشرةً في المساحة المشتركة مع ${formState.invitedPartyName.ifBlank { "الطرف الآخر" }}",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = LocalAppPalette.current.primaryDark
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.form_intro),
            fontFamily = TajawalFontFamily,
            fontSize = 12.sp,
            color = InkMuted
        )

        if (!formState.isEditing && onApplyExtractedMetadata != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = LocalAppPalette.current.softSurface,
                border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !isExtractingOcr) {
                        ocrEmptyNotice = null
                        showOcrPrefillScanner = true
                    }
                    .testTag("form_scan_prefill_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LocalAppPalette.current.primaryTint),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isExtractingOcr) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = LocalAppPalette.current.primaryDark,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = null,
                                tint = LocalAppPalette.current.primaryDark,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isExtractingOcr) {
                                "جارٍ استخراج البيانات بالعربية والإنجليزية محليًا..."
                            } else {
                                "مسح عقد لتعبئة البيانات تلقائيًا (OCR)"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = LocalAppPalette.current.primaryDark
                        )
                        Text(
                            text = "التقط أو اختر صورة العقد لاستخراج الاسم والتاريخ والمبلغ والبنود تلقائيًا",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkMuted
                        )
                    }
                }
            }

            formState.ocrAutofillSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LocalAppPalette.current.primaryTint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_ocr_autofill_summary")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = LocalAppPalette.current.primaryDark,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = summary,
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = LocalAppPalette.current.primaryDark
                        )
                    }
                }
            }

            ocrEmptyNotice?.let { notice ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = notice,
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = OverdueColor
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (showOcrPrefillScanner && onApplyExtractedMetadata != null) {
            DocumentScannerDialog(
                initialMode = DocumentScannerMode.CONTRACT,
                showTitleInput = false,
                saveButtonLabel = "استخراج البيانات وتعبئة النموذج",
                onDismiss = { showOcrPrefillScanner = false },
                onBitmapScanned = { scannedBitmap ->
                    showOcrPrefillScanner = false
                    isExtractingOcr = true
                    ocrScope.launch {
                        val metadata = DocumentOcrHelper.extractMetadataFromBitmap(scannedBitmap, context)
                        isExtractingOcr = false
                        if (metadata.rawText.isBlank()) {
                            ocrEmptyNotice = "لم يتم العثور على نص واضح في الصورة — جرّب إضاءة أفضل أو فِلتر نص واضح."
                        } else {
                            onApplyExtractedMetadata(metadata)
                        }
                    }
                },
                onDocumentScanned = { _, _ ->
                    showOcrPrefillScanner = false
                }
            )
        }

        FieldLabel(label = stringResource(R.string.field_template))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(ContractType.entries) { type ->
                val selected = type == formState.contractType
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) LocalAppPalette.current.primaryTint else SoftSurface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) LocalAppPalette.current.primaryDark else BorderLine
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onTypeChange(type) }
                        .testTag("template_chip_${type.name}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = type.icon,
                            contentDescription = null,
                            tint = if (selected) LocalAppPalette.current.primaryDark else type.contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = type.shortLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (selected) LocalAppPalette.current.primaryDark else InkPrimary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FieldLabel(label = "عنوان العقد", required = true)
        OutlinedTextField(
            value = formState.title,
            onValueChange = onTitleChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.field_title_placeholder),
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkPlaceholder
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("form_title_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(label = stringResource(R.string.field_person), optional = true)
                OutlinedTextField(
                    value = formState.invitedPartyName,
                    onValueChange = onPartyNameChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_person_placeholder),
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_party_input")
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(label = stringResource(R.string.field_contact), optional = true)
                OutlinedTextField(
                    value = formState.invitedPartyContact,
                    onValueChange = onPartyContactChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.field_contact_placeholder),
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_contact_input")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FieldLabel(label = stringResource(R.string.field_details), optional = true)
        OutlinedTextField(
            value = formState.terms,
            onValueChange = onTermsChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.field_details_placeholder),
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkPlaceholder
                )
            },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(10.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("form_terms_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(label = stringResource(R.string.field_due_date), optional = true)
                val formattedDate = if (formState.dueDate.isNotBlank()) {
                    AgreementFormatters.formatDate(formState.dueDate)
                } else {
                    ""
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = formattedDate,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.field_due_date_placeholder),
                                fontFamily = TajawalFontFamily,
                                fontSize = 12.sp,
                                color = InkPlaceholder
                            )
                        },
                        trailingIcon = {
                            if (formState.dueDate.isNotBlank()) {
                                IconButton(
                                    onClick = { onDueDateChange("") },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.clear_date),
                                        tint = InkMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarToday,
                                    contentDescription = stringResource(R.string.field_due_date),
                                    tint = InkMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("form_date_input")
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(end = if (formState.dueDate.isNotBlank()) 44.dp else 0.dp)
                            .clickable { showDatePicker = true }
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(label = stringResource(R.string.field_amount), optional = true)
                OutlinedTextField(
                    value = formState.amountText,
                    onValueChange = onAmountChange,
                    placeholder = {
                        Text(
                            text = "0",
                            fontFamily = TajawalFontFamily,
                            fontSize = 13.sp,
                            color = InkPlaceholder
                        )
                    },
                    suffix = {
                        Text(
                            text = stringResource(R.string.currency_egp),
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkSubtle
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_amount_input")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        DocumentCategoryTagSelector(
            selectedCategory = formState.effectiveCategory,
            selectedTags = formState.tags,
            onCategorySelected = onCategorySelected,
            onTagsChanged = onTagsChanged,
            compact = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SoftSurface,
            border = BorderStroke(1.dp, BorderLine),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = LocalAppPalette.current.primaryDark,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "اشتراط موافقة صريحة بمصادقة حديثة",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = "يطلب تأكيد بنود العقد عبر البصمة أو Passkey عند التوقيع دون أي رسائل.",
                            fontFamily = TajawalFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }
                }
                Switch(
                    checked = formState.requireFreshApproval,
                    onCheckedChange = onRequireFreshApprovalChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = LocalAppPalette.current.primaryDark
                    ),
                    modifier = Modifier.testTag("form_require_fresh_approval_switch")
                )
            }
        }

        if (!formState.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = formState.errorMessage,
                fontFamily = TajawalFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = OverdueColor,
                modifier = Modifier.testTag("form_error")
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSubmit(true) },
                enabled = !formState.isSubmitting,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalAppPalette.current.primaryDark,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("submit_send_contract_button")
            ) {
                if (formState.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (formState.isEditing) {
                        "حفظ وإرسال للموافقة"
                    } else if (formState.isInSharedSpace) {
                        "إنشاء وإضافة للمساحة المشتركة"
                    } else {
                        stringResource(R.string.submit_save)
                    },
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!formState.isInSharedSpace) {
                    OutlinedButton(
                        onClick = { onSubmit(false) },
                        enabled = !formState.isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, LocalAppPalette.current.primaryDark.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardWhite,
                            contentColor = LocalAppPalette.current.primaryDark
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("submit_draft_contract_button")
                    ) {
                        Text(
                            text = if (formState.isEditing) {
                                stringResource(R.string.submit_update)
                            } else {
                                "حفظ كمسودة"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }

                if (formState.isEditing || showCancelAlways) {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !formState.isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CardWhite,
                            contentColor = InkMuted
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("cancel_form_button")
                    ) {
                        Text(
                            text = stringResource(R.string.cancel_button),
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = Color(0xFF9A9D94),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.privacy_note),
                fontFamily = TajawalFontFamily,
                fontSize = 11.sp,
                color = Color(0xFF9A9D94),
                lineHeight = 16.sp
            )
        }
    }

    if (showDatePicker) {
        val initialMillis = remember(formState.dueDate) {
            runCatching {
                LocalDate.parse(formState.dueDate)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = datePickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val selectedDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            onDueDateChange(selectedDate.toString())
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(
                        text = "اختيار",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = LocalAppPalette.current.primaryDark
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(
                        text = stringResource(R.string.cancel_button),
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun FieldLabel(
    label: String,
    required: Boolean = false,
    optional: Boolean = false
) {
    Row(
        modifier = Modifier.padding(bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = InkPrimary,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                ) {
                    append(label)
                }
                if (required) {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFFD2785E),
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    ) {
                        append(" *")
                    }
                }
                if (optional) {
                    withStyle(
                        SpanStyle(
                            color = Color(0xFFA1A39B),
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 10.sp
                        )
                    ) {
                        append("  ")
                        append(stringResource(R.string.optional_label))
                    }
                }
            }
        )
    }
}
