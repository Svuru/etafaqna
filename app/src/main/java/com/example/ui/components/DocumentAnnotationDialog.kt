package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.AiAnalysisUiState
import com.example.data.ContractExpiryReminder
import com.example.data.DocumentAnnotationType
import com.example.data.SpaceDocument
import com.example.data.SpaceDocumentAnnotation
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.util.ExtractedExpiryDateCandidate
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class AnnotationToolMode(val label: String) {
    VIEW("عرض"),
    NOTE("ملاحظة"),
    HIGHLIGHT("تظليل"),
    STAMP("ختم")
}

private data class AnnotationColorPreset(
    val hex: String,
    val label: String,
    val color: Color
)

private val colorPresets = listOf(
    AnnotationColorPreset("#FACC15", "أصفر", Color(0xFFFACC15)),
    AnnotationColorPreset("#F59E0B", "كهرماني", Color(0xFFF59E0B)),
    AnnotationColorPreset("#15803D", "أخضر", Color(0xFF15803D)),
    AnnotationColorPreset("#2563EB", "أزرق", Color(0xFF2563EB)),
    AnnotationColorPreset("#DC2626", "أحمر", Color(0xFFDC2626))
)

private val stampPresets = listOf(
    "معتمد ✓",
    "تمت المراجعة",
    "نسخة طبق الأصل",
    "سري للغاية",
    "تم الاستلام"
)

@Composable
fun DocumentAnnotationDialog(
    document: SpaceDocument,
    annotations: List<SpaceDocumentAnnotation>,
    currentUserId: String,
    isBusy: Boolean,
    aiState: AiAnalysisUiState = AiAnalysisUiState.Idle,
    expiryCandidates: List<ExtractedExpiryDateCandidate> = emptyList(),
    activeExpiryReminder: ContractExpiryReminder? = null,
    onOpenExpiryReminder: () -> Unit = {},
    onAnalyzeWithAi: () -> Unit = {},
    onToggleObligation: (String) -> Unit = {},
    onAddAnnotation: (
        type: DocumentAnnotationType,
        colorHex: String,
        xNorm: Double,
        yNorm: Double,
        widthNorm: Double?,
        heightNorm: Double?,
        text: String
    ) -> Unit,
    onDeleteAnnotation: (SpaceDocumentAnnotation) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val timeFmt = remember { SimpleDateFormat("d MMM · hh:mm a", Locale.forLanguageTag("ar-EG")) }

    val bitmap: Bitmap? = remember(document.previewBase64) {
        document.previewBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }

    var mode by remember { mutableStateOf(AnnotationToolMode.VIEW) }
    var selectedColor by remember { mutableStateOf(colorPresets[1]) }
    var noteText by remember { mutableStateOf("") }
    var selectedStamp by remember { mutableStateOf(stampPresets[0]) }

    // Draft coordinates normalized 0..1
    var draftX by remember { mutableFloatStateOf(0.5f) }
    var draftY by remember { mutableFloatStateOf(0.45f) }
    var hasDraftPoint by remember { mutableStateOf(false) }

    // Drag-to-highlight normalized rectangle
    var hlStartX by remember { mutableFloatStateOf(0.18f) }
    var hlStartY by remember { mutableFloatStateOf(0.35f) }
    var hlEndX by remember { mutableFloatStateOf(0.75f) }
    var hlEndY by remember { mutableFloatStateOf(0.45f) }
    var hasDraftHighlight by remember { mutableStateOf(false) }

    var highlightedAnnotationId by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp)
                .testTag("document_annotation_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = document.title.ifBlank { document.fileName },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "رافع المستند: ${document.uploadedByName} · ${(document.sizeBytes / 1024).coerceAtLeast(1)} KB",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkMuted
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("annotation_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إغلاق",
                            tint = InkPrimary
                        )
                    }
                }

                // Tool Mode Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnnotationToolMode.entries.forEach { tool ->
                        val selected = tool == mode
                        val icon = when (tool) {
                            AnnotationToolMode.VIEW -> Icons.Rounded.Visibility
                            AnnotationToolMode.NOTE -> Icons.Rounded.StickyNote2
                            AnnotationToolMode.HIGHLIGHT -> Icons.Rounded.BorderColor
                            AnnotationToolMode.STAMP -> Icons.Rounded.Approval
                        }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                mode = tool
                                if (tool == AnnotationToolMode.HIGHLIGHT) {
                                    selectedColor = colorPresets[0]
                                } else if (tool == AnnotationToolMode.STAMP) {
                                    selectedColor = colorPresets[2]
                                } else if (tool == AnnotationToolMode.NOTE) {
                                    selectedColor = colorPresets[1]
                                }
                            },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(
                                    text = tool.label,
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primaryTint,
                                selectedLabelColor = palette.primaryDark,
                                selectedLeadingIconColor = palette.primaryDark
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("annotation_mode_${tool.name.lowercase()}")
                        )
                    }
                }

                // Color presets when editing
                if (mode != AnnotationToolMode.VIEW) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "اللون:",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                        colorPresets.forEachIndexed { idx, preset ->
                            val isChosen = selectedColor.hex == preset.hex
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(preset.color)
                                    .border(
                                        width = if (isChosen) 3.dp else 1.dp,
                                        color = if (isChosen) InkPrimary else BorderLine,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = preset }
                                    .testTag("annotation_color_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isChosen) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = preset.label,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = when (mode) {
                            AnnotationToolMode.NOTE -> "اضغط على أي موضع في المستند لتثبيت الملاحظة الرقمية:"
                            AnnotationToolMode.HIGHLIGHT -> "اسحب إصبعك فوق الجزء المطلوب تظليله أو اضغط لوضعه:"
                            AnnotationToolMode.STAMP -> "اختر الختم واضغط على الموضع المناسب في المستند:"
                            AnnotationToolMode.VIEW -> ""
                        },
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = palette.primaryDark,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Stamp presets row
                if (mode == AnnotationToolMode.STAMP) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        stampPresets.forEachIndexed { idx, stamp ->
                            val isSelected = selectedStamp == stamp
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedStamp = stamp },
                                label = {
                                    Text(
                                        text = stamp,
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = selectedColor.color.copy(alpha = 0.16f),
                                    selectedLabelColor = selectedColor.color
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("annotation_stamp_preset_$idx")
                            )
                        }
                    }
                }

                // Interactive Document Canvas
                val aspect = remember(bitmap) {
                    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                        (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.6f, 1.45f)
                    } else {
                        0.78f
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(1.5.dp, palette.cardBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(mode) {
                                if (mode == AnnotationToolMode.HIGHLIGHT) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            hlStartX = nx
                                            hlStartY = ny
                                            hlEndX = (nx + 0.15f).coerceIn(0f, 1f)
                                            hlEndY = (ny + 0.06f).coerceIn(0f, 1f)
                                            hasDraftHighlight = true
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            hlEndX = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            hlEndY = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        }
                                    )
                                }
                            }
                            .pointerInput(mode) {
                                if (mode != AnnotationToolMode.VIEW) {
                                    detectTapGestures { offset ->
                                        val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
                                        val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
                                        if (mode == AnnotationToolMode.HIGHLIGHT) {
                                            hlStartX = (nx - 0.18f).coerceIn(0.02f, 0.78f)
                                            hlStartY = (ny - 0.04f).coerceIn(0.02f, 0.90f)
                                            hlEndX = (hlStartX + 0.36f).coerceIn(0.08f, 0.98f)
                                            hlEndY = (hlStartY + 0.08f).coerceIn(0.06f, 0.98f)
                                            hasDraftHighlight = true
                                        } else {
                                            draftX = nx
                                            draftY = ny
                                            hasDraftPoint = true
                                        }
                                    }
                                }
                            }
                            .testTag("document_annotation_canvas")
                    ) {
                        val density = LocalDensity.current
                        val boxWidthPx = with(density) { maxWidth.toPx() }
                        val boxHeightPx = with(density) { maxHeight.toPx() }

                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = document.title,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            // Stylized PDF placeholder page when no raster preview exists
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFFDFCF9))
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PictureAsPdf,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = document.title.ifBlank { document.fileName },
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = InkPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "ملف PDF مؤرشف — يمكنك وضع الملاحظات والأختام مباشرة",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = InkMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Highlight & Draft Highlight Layer
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            annotations.filter {
                                it.annotationTypeEnum == DocumentAnnotationType.HIGHLIGHT
                            }.forEach { hl ->
                                val c = parseColorHex(hl.colorHex, Color(0xFFFACC15))
                                val left = hl.xNorm.toFloat() * size.width
                                val top = hl.yNorm.toFloat() * size.height
                                val w = ((hl.widthNorm ?: 0.30).toFloat() * size.width).coerceAtLeast(18f)
                                val h = ((hl.heightNorm ?: 0.08).toFloat() * size.height).coerceAtLeast(14f)
                                drawRect(
                                    color = c.copy(alpha = 0.32f),
                                    topLeft = Offset(left, top),
                                    size = Size(w, h)
                                )
                                drawRect(
                                    color = c.copy(alpha = 0.85f),
                                    topLeft = Offset(left, top),
                                    size = Size(w, h),
                                    style = Stroke(width = if (highlightedAnnotationId == hl.id) 4f else 2f)
                                )
                            }

                            if (mode == AnnotationToolMode.HIGHLIGHT && hasDraftHighlight) {
                                val minX = min(hlStartX, hlEndX)
                                val minY = min(hlStartY, hlEndY)
                                val w = abs(hlEndX - hlStartX).coerceAtLeast(0.05f)
                                val h = abs(hlEndY - hlStartY).coerceAtLeast(0.04f)
                                drawRect(
                                    color = selectedColor.color.copy(alpha = 0.34f),
                                    topLeft = Offset(minX * size.width, minY * size.height),
                                    size = Size(w * size.width, h * size.height)
                                )
                                drawRect(
                                    color = selectedColor.color,
                                    topLeft = Offset(minX * size.width, minY * size.height),
                                    size = Size(w * size.width, h * size.height),
                                    style = Stroke(width = 3f)
                                )
                            }
                        }

                        // Saved Stamps Layer
                        annotations.filter {
                            it.annotationTypeEnum == DocumentAnnotationType.STAMP
                        }.forEach { stamp ->
                            val stampColor = parseColorHex(stamp.colorHex, Color(0xFF15803D))
                            val pxX = (stamp.xNorm.toFloat() * boxWidthPx).roundToInt()
                            val pxY = (stamp.yNorm.toFloat() * boxHeightPx).roundToInt()
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset((pxX - 95).coerceAtLeast(8), (pxY - 38).coerceAtLeast(8)) }
                                    .rotate(-8f)
                                    .border(2.dp, stampColor, RoundedCornerShape(8.dp))
                                    .background(stampColor.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                    .clickable { highlightedAnnotationId = stamp.id }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = stamp.text.ifBlank { "معتمد" },
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = stampColor
                                    )
                                    Text(
                                        text = stamp.authorName,
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 9.sp,
                                        color = stampColor.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }

                        // Saved Note Pins Layer
                        val noteList = annotations.filter { it.annotationTypeEnum == DocumentAnnotationType.NOTE }
                        noteList.forEachIndexed { index, note ->
                            val pinColor = parseColorHex(note.colorHex, Color(0xFFF59E0B))
                            val pxX = (note.xNorm.toFloat() * boxWidthPx).roundToInt()
                            val pxY = (note.yNorm.toFloat() * boxHeightPx).roundToInt()
                            val isSelectedPin = highlightedAnnotationId == note.id
                            Surface(
                                shape = CircleShape,
                                color = pinColor,
                                border = BorderStroke(if (isSelectedPin) 3.dp else 1.5.dp, Color.White),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .offset { IntOffset((pxX - 24).coerceAtLeast(4), (pxY - 24).coerceAtLeast(4)) }
                                    .size(28.dp)
                                    .clickable { highlightedAnnotationId = note.id }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = DmSansFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        // Live Draft Pin for Note / Stamp
                        if ((mode == AnnotationToolMode.NOTE || mode == AnnotationToolMode.STAMP) && hasDraftPoint) {
                            val pxX = (draftX * boxWidthPx).roundToInt()
                            val pxY = (draftY * boxHeightPx).roundToInt()
                            if (mode == AnnotationToolMode.STAMP) {
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset((pxX - 90).coerceAtLeast(8), (pxY - 32).coerceAtLeast(8)) }
                                        .rotate(-8f)
                                        .border(2.dp, selectedColor.color, RoundedCornerShape(8.dp))
                                        .background(selectedColor.color.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = selectedStamp,
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = selectedColor.color
                                    )
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = selectedColor.color,
                                    border = BorderStroke(2.dp, InkPrimary),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .offset { IntOffset((pxX - 24).coerceAtLeast(4), (pxY - 24).coerceAtLeast(4)) }
                                        .size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.StickyNote2,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Input & Confirm bar for active editing mode
                if (mode != AnnotationToolMode.VIEW) {
                    if (mode == AnnotationToolMode.NOTE || mode == AnnotationToolMode.HIGHLIGHT) {
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = {
                                Text(
                                    text = if (mode == AnnotationToolMode.NOTE) {
                                        "نص الملاحظة الرقمية"
                                    } else {
                                        "وصف التظليل (اختياري)"
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp
                                )
                            },
                            placeholder = {
                                Text(
                                    text = "مثال: يرجى مطابقة الرقم مع أصل العقد",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = InkPlaceholder
                                )
                            },
                            maxLines = 2,
                            shape = RoundedCornerShape(11.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = FieldBg,
                                unfocusedContainerColor = FieldBg,
                                focusedBorderColor = palette.primary,
                                unfocusedBorderColor = BorderLine
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("annotation_note_input")
                        )
                    }

                    val canSubmit = when (mode) {
                        AnnotationToolMode.NOTE -> noteText.trim().isNotEmpty()
                        AnnotationToolMode.HIGHLIGHT -> true
                        AnnotationToolMode.STAMP -> selectedStamp.isNotBlank()
                        AnnotationToolMode.VIEW -> false
                    }

                    Button(
                        onClick = {
                            when (mode) {
                                AnnotationToolMode.NOTE -> {
                                    onAddAnnotation(
                                        DocumentAnnotationType.NOTE,
                                        selectedColor.hex,
                                        draftX.toDouble(),
                                        draftY.toDouble(),
                                        null,
                                        null,
                                        noteText.trim()
                                    )
                                    noteText = ""
                                    hasDraftPoint = false
                                    mode = AnnotationToolMode.VIEW
                                }
                                AnnotationToolMode.HIGHLIGHT -> {
                                    val minX = min(hlStartX, hlEndX).coerceIn(0.02f, 0.95f)
                                    val minY = min(hlStartY, hlEndY).coerceIn(0.02f, 0.95f)
                                    val w = abs(hlEndX - hlStartX).coerceIn(0.06f, 0.96f)
                                    val h = abs(hlEndY - hlStartY).coerceIn(0.04f, 0.96f)
                                    onAddAnnotation(
                                        DocumentAnnotationType.HIGHLIGHT,
                                        selectedColor.hex,
                                        minX.toDouble(),
                                        minY.toDouble(),
                                        w.toDouble(),
                                        h.toDouble(),
                                        noteText.trim().ifBlank { "تمييز بند مهم" }
                                    )
                                    noteText = ""
                                    hasDraftHighlight = false
                                    mode = AnnotationToolMode.VIEW
                                }
                                AnnotationToolMode.STAMP -> {
                                    onAddAnnotation(
                                        DocumentAnnotationType.STAMP,
                                        selectedColor.hex,
                                        draftX.toDouble(),
                                        draftY.toDouble(),
                                        null,
                                        null,
                                        selectedStamp
                                    )
                                    hasDraftPoint = false
                                    mode = AnnotationToolMode.VIEW
                                }
                                AnnotationToolMode.VIEW -> Unit
                            }
                        },
                        enabled = !isBusy && canSubmit,
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_annotation_button")
                    ) {
                        Text(
                            text = when (mode) {
                                AnnotationToolMode.NOTE -> "حفظ الملاحظة على المستند"
                                AnnotationToolMode.HIGHLIGHT -> "تثبيت التظليل على المستند"
                                AnnotationToolMode.STAMP -> "تثبيت ختم «$selectedStamp»"
                                AnnotationToolMode.VIEW -> ""
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }

                HorizontalDivider(color = BorderLine)

                // Saved Annotations Log List
                Text(
                    text = "الملاحظات والتظليلات والأختام المسجلة (${annotations.size})",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )

                if (annotations.isEmpty()) {
                    Text(
                        text = "لا توجد ملاحظات أو أختام على هذا المستند بعد. اختر «ملاحظة» أو «تظليل» أو «ختم» لإضافتها.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = InkMuted
                    )
                } else {
                    annotations.forEach { ann ->
                        val badgeColor = parseColorHex(ann.colorHex, palette.primary)
                        val isHighlighted = highlightedAnnotationId == ann.id
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = if (isHighlighted) badgeColor.copy(alpha = 0.10f) else palette.softSurface,
                            border = BorderStroke(1.dp, if (isHighlighted) badgeColor else BorderLine),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { highlightedAnnotationId = ann.id }
                                .testTag("annotation_item_${ann.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = ann.annotationTypeEnum.displayLabel,
                                            fontFamily = TajawalFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = badgeColor
                                        )
                                        Text(
                                            text = "· ${ann.authorName}",
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 11.sp,
                                            color = InkMuted
                                        )
                                        ann.createdAt?.toDate()?.let { d ->
                                            Text(
                                                text = "· ${timeFmt.format(d)}",
                                                fontFamily = TajawalFontFamily,
                                                fontSize = 10.sp,
                                                color = InkMuted
                                            )
                                        }
                                    }
                                    if (ann.text.isNotBlank()) {
                                        Text(
                                            text = ann.text,
                                            fontFamily = TajawalFontFamily,
                                            fontSize = 12.sp,
                                            color = InkDetails
                                        )
                                    }
                                }
                                if (ann.authorUid == currentUserId) {
                                    IconButton(
                                        onClick = { onDeleteAnnotation(ann) },
                                        enabled = !isBusy,
                                        modifier = Modifier.testTag("delete_annotation_${ann.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "حذف",
                                            tint = OverdueColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!document.extractedText.isNullOrBlank()) {
                    var showFullOcr by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.softSurface,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showFullOcr = !showFullOcr }
                            .testTag("doc_ocr_preview_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (showFullOcr) "النص المستخرج بالـ OCR (اضغط للطي)" else "النص المستخرج بالـ OCR (اضغط للتوسيع)",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = palette.primaryDark
                            )
                            Text(
                                text = document.extractedText,
                                fontFamily = TajawalFontFamily,
                                fontSize = 12.sp,
                                color = InkDetails,
                                maxLines = if (showFullOcr) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                if (expiryCandidates.isNotEmpty() || activeExpiryReminder != null) {
                    ExtractedExpiryDatesBannerCard(
                        documentName = document.title.ifBlank { document.fileName },
                        candidates = expiryCandidates,
                        activeReminder = activeExpiryReminder,
                        onOpenReminderDialog = onOpenExpiryReminder
                    )
                }

                AiSummaryChecklistCard(
                    title = "ملخص الذكاء الاصطناعي للمستند",
                    subtitle = "تحليل المستند واستخراج التواريخ والمبالغ والالتزامات",
                    analyzeButtonLabel = "تلخيص المستند بالذكاء الاصطناعي",
                    aiState = aiState,
                    onAnalyze = onAnalyzeWithAi,
                    onToggleObligation = onToggleObligation,
                    testTagPrefix = "space_doc"
                )

                Text(
                    text = "SHA-256: ${document.sha256Hash}",
                    fontFamily = DmSansFontFamily,
                    fontSize = 10.sp,
                    color = InkMuted
                )
            }
        }
    }
}

private fun parseColorHex(hex: String, fallback: Color): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}
