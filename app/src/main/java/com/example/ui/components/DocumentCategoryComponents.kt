package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.DocumentCategory
import com.example.data.DocumentTagHelper
import com.example.ui.HomeCategorizedDocumentItem
import com.example.ui.HomeDocumentSource
import com.example.ui.theme.BorderLine
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily

@Composable
fun DocumentCategoryFilterBar(
    selectedCategory: DocumentCategory?,
    categoryCounts: Map<DocumentCategory, Int>,
    availableTags: List<String>,
    selectedTag: String?,
    onCategorySelected: (DocumentCategory?) -> Unit,
    onTagSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    totalCount: Int? = null,
    testTagPrefix: String = "category_filter_chip"
) {
    val palette = LocalAppPalette.current
    val resolvedTotal = totalCount ?: categoryCounts.values.sum()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val allSelected = selectedCategory == null
            FilterChip(
                selected = allSelected,
                onClick = { onCategorySelected(null) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = if (resolvedTotal > 0) "الكل ($resolvedTotal)" else "الكل",
                        fontFamily = TajawalFontFamily,
                        fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primaryTint,
                    selectedLabelColor = palette.primaryDark,
                    selectedLeadingIconColor = palette.primaryDark,
                    containerColor = palette.surface,
                    labelColor = InkMuted
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTagPrefix}_all")
            )

            DocumentCategory.entries.forEach { category ->
                val count = categoryCounts[category] ?: 0
                val selected = selectedCategory == category
                FilterChip(
                    selected = selected,
                    onClick = {
                        onCategorySelected(if (selected) null else category)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = category.displayLabel,
                            tint = if (selected) category.contentColor else InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (count > 0) "${category.shortLabel} ($count)" else category.shortLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = category.containerColor,
                        selectedLabelColor = category.contentColor,
                        selectedLeadingIconColor = category.contentColor,
                        containerColor = palette.surface,
                        labelColor = InkMuted
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("${testTagPrefix}_${category.name.lowercase()}")
                )
            }
        }

        if (availableTags.isNotEmpty() || !selectedTag.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Label,
                    contentDescription = "تصفية بالوسوم",
                    tint = palette.primary,
                    modifier = Modifier.size(15.dp)
                )
                val displayTags = remember(availableTags, selectedTag) {
                    if (!selectedTag.isNullOrBlank() &&
                        availableTags.none { it.equals(selectedTag, ignoreCase = true) }
                    ) {
                        listOf(selectedTag) + availableTags
                    } else {
                        availableTags
                    }
                }
                displayTags.take(12).forEachIndexed { idx, tag ->
                    val isTagSelected = selectedTag != null && tag.equals(selectedTag, ignoreCase = true)
                    FilterChip(
                        selected = isTagSelected,
                        onClick = { onTagSelected(if (isTagSelected) null else tag) },
                        label = {
                            Text(
                                text = "#$tag",
                                fontFamily = TajawalFontFamily,
                                fontWeight = if (isTagSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp
                            )
                        },
                        trailingIcon = if (isTagSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "إلغاء وسم $tag",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else {
                            null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.secondaryTint,
                            selectedLabelColor = palette.secondaryFg,
                            selectedTrailingIconColor = palette.secondaryFg,
                            containerColor = palette.softSurface,
                            labelColor = InkMuted
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tag_filter_chip_$idx")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentCategoryAndTagsRow(
    category: DocumentCategory,
    tags: List<String>,
    modifier: Modifier = Modifier,
    maxTags: Int = 4,
    onTagClick: ((String) -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    editTestTag: String? = null
) {
    val palette = LocalAppPalette.current
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = category.containerColor
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = category.displayLabel,
                    tint = category.contentColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = category.shortLabel,
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = category.contentColor
                )
            }
        }

        tags.take(maxTags).forEach { tag ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.softSurface,
                border = BorderStroke(1.dp, BorderLine),
                modifier = if (onTagClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onTagClick(tag) }
                } else {
                    Modifier
                }
            ) {
                Text(
                    text = "#$tag",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = InkPrimary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }

        if (tags.size > maxTags) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.softSurface
            ) {
                Text(
                    text = "+${tags.size - maxTags}",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = InkMuted,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        if (onEditClick != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.primaryTint.copy(alpha = 0.7f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onEditClick)
                    .let { if (editTestTag != null) it.testTag(editTestTag) else it }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "تعديل التصنيف والوسوم",
                        tint = palette.primaryDark,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "وسوم",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = palette.primaryDark
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentCategoryTagSelector(
    selectedCategory: DocumentCategory,
    selectedTags: List<String>,
    onCategorySelected: (DocumentCategory) -> Unit,
    onTagsChanged: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val palette = LocalAppPalette.current
    var customTagInput by remember { mutableStateOf("") }

    val tryAddCustomTag = {
        val parsed = DocumentTagHelper.parseTagsInput(customTagInput)
        if (parsed.isNotEmpty()) {
            onTagsChanged(DocumentTagHelper.normalizeTags(selectedTags + parsed))
            customTagInput = ""
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "التصنيف والوسوم",
            fontFamily = TajawalFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = InkPrimary
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DocumentCategory.entries.forEach { cat ->
                val selected = cat == selectedCategory
                FilterChip(
                    selected = selected,
                    onClick = { onCategorySelected(cat) },
                    leadingIcon = {
                        Icon(
                            imageVector = cat.icon,
                            contentDescription = cat.displayLabel,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (compact) cat.shortLabel else cat.displayLabel,
                            fontFamily = TajawalFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = cat.containerColor,
                        selectedLabelColor = cat.contentColor,
                        selectedLeadingIconColor = cat.contentColor,
                        containerColor = palette.softSurface,
                        labelColor = InkMuted
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("selector_category_${cat.name.lowercase()}")
                )
            }
        }

        // Suggested tags strip for the selected category
        val suggestions = remember(selectedCategory) {
            (selectedCategory.presetTags + DocumentTagHelper.quickSuggestedTags)
                .distinctBy { it.lowercase() }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            suggestions.forEach { suggestion ->
                val active = selectedTags.any { it.equals(suggestion, ignoreCase = true) }
                FilterChip(
                    selected = active,
                    onClick = {
                        val updated = if (active) {
                            selectedTags.filterNot { it.equals(suggestion, ignoreCase = true) }
                        } else {
                            DocumentTagHelper.normalizeTags(selectedTags + suggestion)
                        }
                        onTagsChanged(updated)
                    },
                    label = {
                        Text(
                            text = if (active) "✓ #$suggestion" else "+ #$suggestion",
                            fontFamily = TajawalFontFamily,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primaryTint,
                        selectedLabelColor = palette.primaryDark,
                        containerColor = palette.surface,
                        labelColor = InkMuted
                    ),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        if (selectedTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectedTags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.primaryTint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                onTagsChanged(selectedTags.filterNot { it.equals(tag, ignoreCase = true) })
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "#$tag",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = palette.primaryDark
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إزالة الوسم $tag",
                                tint = palette.primaryDark,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = customTagInput,
                onValueChange = { customTagInput = it },
                placeholder = {
                    Text(
                        text = "أضف وسمًا مخصصًا (مثال: شقة المعادي)...",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkPlaceholder
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { tryAddCustomTag() }),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = FieldBg,
                    unfocusedContainerColor = FieldBg,
                    focusedBorderColor = palette.primary,
                    unfocusedBorderColor = BorderLine
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_tag_input")
            )
            IconButton(
                onClick = tryAddCustomTag,
                enabled = customTagInput.isNotBlank() && selectedTags.size < DocumentTagHelper.MAX_TAGS,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (customTagInput.isNotBlank()) palette.primary else palette.softSurface
                    )
                    .minimumInteractiveComponentSize()
                    .testTag("add_custom_tag_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "إضافة وسم",
                    tint = if (customTagInput.isNotBlank()) Color.White else InkMuted
                )
            }
        }
    }
}

@Composable
fun DocumentTagEditorDialog(
    documentTitle: String,
    initialCategory: DocumentCategory,
    initialTags: List<String>,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (DocumentCategory, List<String>) -> Unit
) {
    val palette = LocalAppPalette.current
    var category by remember(initialCategory) { mutableStateOf(initialCategory) }
    var tags by remember(initialTags) { mutableStateOf(initialTags) }

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("document_tag_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تصنيف ووسوم المستند",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = documentTitle,
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = InkMuted)
                    }
                }

                HorizontalDivider(color = BorderLine)

                DocumentCategoryTagSelector(
                    selectedCategory = category,
                    selectedTags = tags,
                    onCategorySelected = { category = it },
                    onTagsChanged = { tags = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderLine),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                    }
                    Button(
                        onClick = { onSave(category, tags) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("save_document_tags_button")
                    ) {
                        Text(
                            text = "حفظ التصنيف",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CategorizedDocumentsQuickSection(
    documents: List<HomeCategorizedDocumentItem>,
    selectedCategory: DocumentCategory?,
    selectedTag: String?,
    onOpenSpace: (String) -> Unit,
    onOpenContract: (String) -> Unit,
    onClearCategoryFilter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    if (documents.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("categorized_documents_quick_section")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val subtitle = buildString {
                        if (selectedCategory != null) append("تصنيف: ${selectedCategory.displayLabel}")
                        if (!selectedTag.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("وسم: #$selectedTag")
                        }
                        if (isEmpty()) append("مطابقة لبحثك")
                    }
                    Text(
                        text = "المستندات المصنفة (${documents.size})",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = InkPrimary
                    )
                    Text(
                        text = subtitle,
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = palette.primaryDark
                    )
                }
                if (selectedCategory != null || !selectedTag.isNullOrBlank()) {
                    TextButton(
                        onClick = onClearCategoryFilter,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "إلغاء التصفية",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.primaryDark
                        )
                    }
                }
            }

            documents.take(8).forEach { item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, BorderLine),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            when (item.source) {
                                HomeDocumentSource.SPACE_DOCUMENT -> onOpenSpace(item.parentId)
                                HomeDocumentSource.CONTRACT_ATTACHMENT -> onOpenContract(item.parentId)
                            }
                        }
                        .testTag("quick_doc_item_${item.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(item.category.containerColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (item.mimeType.contains("pdf")) {
                                    Icons.Outlined.PictureAsPdf
                                } else {
                                    Icons.Outlined.Description
                                },
                                contentDescription = item.category.displayLabel,
                                tint = item.category.contentColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = item.title,
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderShared,
                                    contentDescription = null,
                                    tint = InkMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (item.source == HomeDocumentSource.SPACE_DOCUMENT) {
                                        "مساحة: ${item.parentLabel}"
                                    } else {
                                        "مرفق عقد: ${item.parentLabel}"
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DocumentCategoryAndTagsRow(
                                category = item.category,
                                tags = item.tags,
                                maxTags = 3
                            )
                            if (!item.matchedSnippet.isNullOrBlank()) {
                                Text(
                                    text = item.matchedSnippet,
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 11.sp,
                                    color = palette.primaryDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "فتح ←",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = palette.primary
                        )
                    }
                }
            }
        }
    }
}
