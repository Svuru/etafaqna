package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DashedBorder
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily
import com.example.util.CryptoAndPdfUtils
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

@Composable
fun SignaturePadDialog(
    contractTitle: String,
    snapshotHash: String,
    signerUid: String,
    isIdVerified: Boolean,
    onConfirmSign: (svgPath: String, signatureImageBase64: String, signatureHash: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(560, 220)) }
    var acceptedTerms by remember { mutableStateOf(false) }

    val inkOptions = remember(palette.primaryDark) {
        listOf(
            Color(0xFF1E2421) to "أسود",
            Color(0xFF1B4D89) to "أزرق",
            palette.primaryDark to "لون المظهر"
        )
    }
    var selectedInkIdx by remember { mutableIntStateOf(1) }
    var thickPen by remember { mutableStateOf(false) }

    val selectedInk = inkOptions.getOrElse(selectedInkIdx) { inkOptions.first() }.first
    val strokeWidthDp = if (thickPen) 4.2f else 2.8f
    val hasInk = strokes.isNotEmpty() || currentStroke.size >= 2

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Draw,
                    contentDescription = null,
                    tint = palette.primary
                )
                Text(
                    text = "التوقيع الرقمي والموافقة",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "العقد: $contractTitle",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = InkPrimary
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primaryTint
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = palette.primaryDark,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isIdVerified) {
                                    "مستوى التحقق: هوية وسيلفي حيّ + حساب Google"
                                } else {
                                    "مستوى التحقق: حساب Google موثق"
                                },
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = palette.primaryDark
                            )
                        }
                        Text(
                            text = "سيتم توليد صورة توقيع مرئية (PNG) وبصمة تشفير SHA-256 وحفظهما مع بيانات العقد.",
                            fontFamily = TajawalFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
                        )
                    }
                }

                // Ink color + thickness toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "الحبر:",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkMuted
                        )
                        inkOptions.forEachIndexed { idx, (color, label) ->
                            val isSelected = idx == selectedInkIdx
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) palette.primary else BorderLine,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedInkIdx = idx }
                                    .testTag("signature_ink_$idx")
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = !thickPen,
                            onClick = { thickPen = false },
                            label = { Text("رفيع", fontFamily = TajawalFontFamily, fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primaryTint,
                                selectedLabelColor = palette.primaryDark
                            )
                        )
                        FilterChip(
                            selected = thickPen,
                            onClick = { thickPen = true },
                            label = { Text("عريض", fontFamily = TajawalFontFamily, fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primaryTint,
                                selectedLabelColor = palette.primaryDark
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ارسم توقيعك داخل الإطار:",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = InkPrimary
                    )
                    TextButton(
                        onClick = {
                            strokes.clear()
                            currentStroke = emptyList()
                        },
                        modifier = Modifier.testTag("clear_signature_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "مسح التوقيع",
                            tint = InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "مسح",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp,
                            color = InkMuted
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    color = FieldBg,
                    border = BorderStroke(1.2.dp, DashedBorder)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!hasInk) {
                            Text(
                                text = "وقّع هنا بإصبعك",
                                fontFamily = TajawalFontFamily,
                                fontSize = 13.sp,
                                color = InkSubtle,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            currentStroke = listOf(offset)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentStroke = currentStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (currentStroke.size >= 2) {
                                                strokes.add(currentStroke)
                                            }
                                            currentStroke = emptyList()
                                        },
                                        onDragCancel = {
                                            currentStroke = emptyList()
                                        }
                                    )
                                }
                                .testTag("signature_canvas")
                        ) {
                            // Subtle guide baseline at bottom of pad
                            val baseLineY = size.height * 0.78f
                            drawLine(
                                color = BorderLine.copy(alpha = 0.7f),
                                start = Offset(24.dp.toPx(), baseLineY),
                                end = Offset(size.width - 24.dp.toPx(), baseLineY),
                                strokeWidth = 1.dp.toPx()
                            )

                            val drawStroke: (List<Offset>) -> Unit = { pts ->
                                if (pts.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { pt -> lineTo(pt.x, pt.y) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = selectedInk,
                                        style = Stroke(
                                            width = strokeWidthDp.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }
                            strokes.forEach(drawStroke)
                            drawStroke(currentStroke)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = acceptedTerms,
                        onCheckedChange = { acceptedTerms = it },
                        colors = CheckboxDefaults.colors(checkedColor = palette.primary),
                        modifier = Modifier.testTag("signature_consent_checkbox")
                    )
                    Text(
                        text = "أقر بموافقتي على بنود هذا العقد وأفهم أن التوقيع يولّد صورة توقيع وبصمة SHA-256 موثقة ويمنع التعديل بعد اكتمال التوقيعات.",
                        fontFamily = TajawalFontFamily,
                        fontSize = 11.sp,
                        color = InkMuted,
                        lineHeight = 16.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val allStrokes = if (currentStroke.size >= 2) {
                        strokes + listOf(currentStroke)
                    } else {
                        strokes.toList()
                    }
                    val svg = serializeStrokesToSvgPath(allStrokes)
                    if (svg.length >= 3) {
                        val pngBytes = renderStrokesToPngBytes(
                            strokes = allStrokes,
                            sourceWidth = canvasSize.width.coerceAtLeast(1),
                            sourceHeight = canvasSize.height.coerceAtLeast(1),
                            inkColorArgb = selectedInk.toArgb(),
                            strokeFactor = if (thickPen) 7f else 5f
                        )
                        val imageBase64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
                        val signatureHash = CryptoAndPdfUtils.computeDigitalSignatureHash(
                            pngBytes = pngBytes,
                            svgPath = svg,
                            contractHash = snapshotHash,
                            signerUid = signerUid
                        )
                        onConfirmSign(svg, imageBase64, signatureHash)
                    }
                },
                enabled = hasInk && acceptedTerms,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_signature_button")
            ) {
                Text(
                    text = "تأكيد وحفظ التوقيع",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderLine),
                modifier = Modifier.testTag("cancel_signature_button")
            ) {
                Text(
                    text = "إلغاء",
                    fontFamily = TajawalFontFamily,
                    color = InkMuted
                )
            }
        }
    )
}

private fun renderStrokesToPngBytes(
    strokes: List<List<Offset>>,
    sourceWidth: Int,
    sourceHeight: Int,
    inkColorArgb: Int,
    strokeFactor: Float
): ByteArray {
    val outW = 560
    val outH = 220
    val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)

    val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#E3E6DE")
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }
    canvas.drawLine(36f, outH * 0.78f, outW - 36f, outH * 0.78f, baselinePaint)

    val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColorArgb
        style = Paint.Style.STROKE
        strokeWidth = strokeFactor
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    val sx = outW.toFloat() / sourceWidth.toFloat().coerceAtLeast(1f)
    val sy = outH.toFloat() / sourceHeight.toFloat().coerceAtLeast(1f)

    strokes.forEach { pts ->
        if (pts.size >= 2) {
            val path = AndroidPath()
            path.moveTo(pts.first().x * sx, pts.first().y * sy)
            pts.drop(1).forEach { pt ->
                path.lineTo(pt.x * sx, pt.y * sy)
            }
            canvas.drawPath(path, inkPaint)
        }
    }

    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    bitmap.recycle()
    return out.toByteArray()
}

private fun serializeStrokesToSvgPath(strokes: List<List<Offset>>): String {
    val sb = StringBuilder()
    strokes.forEach { stroke ->
        if (stroke.size >= 2) {
            val step = if (stroke.size > 80) 2 else 1
            val first = stroke.first()
            sb.append("M ").append(first.x.roundToInt()).append(" ").append(first.y.roundToInt()).append(" ")
            var idx = step
            while (idx < stroke.size) {
                val pt = stroke[idx]
                sb.append("L ").append(pt.x.roundToInt()).append(" ").append(pt.y.roundToInt()).append(" ")
                idx += step
            }
            val last = stroke.last()
            sb.append("L ").append(last.x.roundToInt()).append(" ").append(last.y.roundToInt()).append(" ")
        }
    }
    return sb.toString().trim().take(24_000)
}
