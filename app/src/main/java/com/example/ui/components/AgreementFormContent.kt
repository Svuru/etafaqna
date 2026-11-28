package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.data.AgreementCategory
import com.example.ui.AgreementFormState
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardWhite
import com.example.ui.theme.FieldBg
import com.example.ui.theme.GreenFormTint
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgreementFormContent(
    formState: AgreementFormState,
    showCancelAlways: Boolean,
    onTitleChange: (String) -> Unit,
    onPersonChange: (String) -> Unit,
    onCategoryChange: (AgreementCategory) -> Unit,
    onDetailsChange: (String) -> Unit,
    onDueDateChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var categoryExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = FieldBg,
        unfocusedContainerColor = FieldBg,
        focusedBorderColor = Color(0xFF9BB38C),
        unfocusedBorderColor = Color(0xFFE8E9E2),
        focusedTextColor = InkPrimary,
        unfocusedTextColor = InkPrimary,
        cursorColor = GreenPrimary
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(41.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(GreenFormTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = GreenPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.form_eyebrow),
                    fontFamily = TajawalFontFamily,
                    fontSize = 11.sp,
                    color = InkSubtle
                )
                Text(
                    text = if (formState.isEditing) {
                        stringResource(R.string.form_title_edit)
                    } else {
                        stringResource(R.string.form_title_new)
                    },
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    color = InkPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.form_intro),
            fontFamily = TajawalFontFamily,
            fontSize = 12.sp,
            color = InkMuted
        )

        Spacer(modifier = Modifier.height(14.dp))

        FieldLabel(
            label = stringResource(R.string.field_title),
            required = true
        )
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
                FieldLabel(label = stringResource(R.string.field_person))
                OutlinedTextField(
                    value = formState.person,
                    onValueChange = onPersonChange,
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
                        .testTag("form_person_input")
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(label = stringResource(R.string.field_category))
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = !categoryExpanded }
                ) {
                    OutlinedTextField(
                        value = formState.category.displayLabel,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded)
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("form_category_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false },
                        containerColor = CardWhite
                    ) {
                        AgreementCategory.entries.forEach { category ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = category.displayLabel,
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 13.sp,
                                        color = InkPrimary
                                    )
                                },
                                onClick = {
                                    onCategoryChange(category)
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FieldLabel(
            label = stringResource(R.string.field_details),
            optional = true
        )
        OutlinedTextField(
            value = formState.details,
            onValueChange = onDetailsChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.field_details_placeholder),
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkPlaceholder
                )
            },
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(10.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("form_details_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(
                    label = stringResource(R.string.field_due_date),
                    optional = true
                )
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
                    // Transparent click overlay for opening DatePicker cleanly
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(end = if (formState.dueDate.isNotBlank()) 44.dp else 0.dp)
                            .clickable { showDatePicker = true }
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                FieldLabel(
                    label = stringResource(R.string.field_amount),
                    optional = true
                )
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onSubmit,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenPrimary,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("submit_agreement_button")
            ) {
                Text(
                    text = if (formState.isEditing) {
                        stringResource(R.string.submit_update)
                    } else {
                        stringResource(R.string.submit_save)
                    },
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            if (formState.isEditing || showCancelAlways) {
                OutlinedButton(
                    onClick = onCancel,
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
                color = Color(0xFF9A9D94)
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
                        text = stringResource(R.string.submit_save),
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = GreenPrimary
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
