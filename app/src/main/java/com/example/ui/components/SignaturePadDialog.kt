package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DashedBorder
import com.example.ui.theme.FieldBg
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.GreenTintBadge
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSubtle
import com.example.ui.theme.TajawalFontFamily
import com.example.util.CryptoAndPdfUtils
import kotlin.math.roundToInt

@Composable
fun SignaturePadDialog(
    contractTitle: String,
    snapshotHash: String,
    isIdVerified: Boolean,
    onConfirmSign: (svgPath: String) -> Unit,
    onDismiss: () -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var acceptedTerms by remember { mutableStateOf(false) }

    val hasInk = strokes.isNotEmpty() || currentStroke.size >= 2

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                text = "التوقيع الرقمي والموافقة",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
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
                    color = GreenTintBadge
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isIdVerified) {
                                "مستوى التحقق: هوية وسيلفي حيّ + حساب Google"
                            } else {
                                "مستوى التحقق: حساب Google موثق"
                            },
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = GreenPrimary
                        )
                        Text(
                            text = "الجهاز: ${CryptoAndPdfUtils.deviceModelString()} · بصمة العقد: ${snapshotHash.take(16)}...",
                            fontFamily = TajawalFontFamily,
                            fontSize = 10.sp,
                            color = InkMuted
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
                        Spacer(modifier = Modifier.size(4.dp))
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
                        .height(160.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    color = FieldBg,
                    border = BorderStroke(1.dp, DashedBorder)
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
                            val drawStroke: (List<Offset>) -> Unit = { pts ->
                                if (pts.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { pt -> lineTo(pt.x, pt.y) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = InkPrimary,
                                        style = Stroke(
                                            width = 3.dp.toPx(),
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
                        colors = CheckboxDefaults.colors(checkedColor = GreenPrimary),
                        modifier = Modifier.testTag("signature_consent_checkbox")
                    )
                    Text(
                        text = "أقر بموافقتي على بنود هذا العقد وأفهم أن التوقيع يوثّق الموافقة ويمنع التعديل بعد اكتمال التوقيعات.",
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
                    val allStrokes = if (currentStroke.size >= 2) strokes + listOf(currentStroke) else strokes.toList()
                    val svg = serializeStrokesToSvgPath(allStrokes)
                    if (svg.length >= 3) {
                        onConfirmSign(svg)
                    }
                },
                enabled = hasInk && acceptedTerms,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenPrimary,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_signature_button")
            ) {
                Text(
                    text = "تأكيد التوقيع",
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
