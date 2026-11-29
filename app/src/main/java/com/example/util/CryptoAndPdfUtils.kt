package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractRecord
import com.example.data.ContractSignature
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProcessedAttachment(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hash: String,
    val previewBase64: String?
)

object CryptoAndPdfUtils {

    private val inviteAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    fun generateInviteCode(length: Int = 8): String {
        return buildString(length) {
            repeat(length) {
                append(inviteAlphabet[secureRandom.nextInt(inviteAlphabet.length)])
            }
        }
    }

    fun deviceModelString(): String {
        val manu = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(manu, ignoreCase = true)) {
            model
        } else {
            "$manu $model"
        }.ifBlank { "Android Device" }.take(90)
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun computeContractSnapshotHash(
        contractType: String,
        title: String,
        terms: String,
        amount: Double?,
        currency: String,
        dueDate: String?
    ): String {
        val canonical = listOf(
            "type=$contractType",
            "title=${title.trim()}",
            "terms=${terms.trim()}",
            "amount=${amount?.toString().orEmpty()}",
            "currency=${currency.trim()}",
            "dueDate=${dueDate.orEmpty().trim()}"
        ).joinToString("|")
        return sha256Hex(canonical)
    }

    fun processImageUri(context: Context, uri: Uri, defaultName: String = "document.jpg"): ProcessedAttachment? {
        return runCatching {
            val resolver = context.contentResolver
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val sha256 = sha256Hex(rawBytes)
            val fileName = queryFileName(context, uri) ?: defaultName
            val mimeType = resolver.getType(uri) ?: "image/jpeg"

            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            val previewBase64 = if (decoded != null) {
                val maxDim = 640
                val scale = minOf(
                    maxDim.toFloat() / decoded.width.coerceAtLeast(1),
                    maxDim.toFloat() / decoded.height.coerceAtLeast(1),
                    1f
                )
                val target = if (scale < 1f) {
                    val m = Matrix().apply { postScale(scale, scale) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                } else {
                    decoded
                }
                var quality = 72
                var jpegBytes: ByteArray
                do {
                    val out = ByteArrayOutputStream()
                    target.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    jpegBytes = out.toByteArray()
                    quality -= 12
                } while (jpegBytes.size > 60_000 && quality >= 30)
                Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            } else {
                null
            }

            ProcessedAttachment(
                fileName = fileName.take(110),
                mimeType = mimeType.take(60),
                sizeBytes = rawBytes.size.toLong().coerceAtLeast(1L),
                sha256Hash = sha256,
                previewBase64 = previewBase64?.takeIf { it.length <= 115_000 }
            )
        }.getOrNull()
    }

    fun processDocumentUri(context: Context, uri: Uri): ProcessedAttachment? {
        return runCatching {
            val resolver = context.contentResolver
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val sha256 = sha256Hex(rawBytes)
            val fileName = queryFileName(context, uri) ?: "document.pdf"
            val mimeType = resolver.getType(uri) ?: "application/pdf"
            ProcessedAttachment(
                fileName = fileName.take(110),
                mimeType = mimeType.take(60),
                sizeBytes = rawBytes.size.toLong().coerceAtLeast(1L),
                sha256Hash = sha256,
                previewBase64 = null
            )
        }.getOrNull()
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }

    fun parseSvgPathToAndroidPath(svgPath: String, targetBounds: RectF): Path {
        val path = Path()
        val tokens = svgPath.trim().split(Regex("\\s+"))
        val points = mutableListOf<Pair<String, Pair<Float, Float>>>()
        var i = 0
        while (i < tokens.size) {
            val cmd = tokens[i]
            if ((cmd == "M" || cmd == "L") && i + 2 < tokens.size) {
                val x = tokens[i + 1].toFloatOrNull()
                val y = tokens[i + 2].toFloatOrNull()
                if (x != null && y != null) {
                    points.add(cmd to (x to y))
                }
                i += 3
            } else {
                i++
            }
        }
        if (points.isEmpty()) return path
        val minX = points.minOf { it.second.first }
        val maxX = points.maxOf { it.second.first }
        val minY = points.minOf { it.second.second }
        val maxY = points.maxOf { it.second.second }
        val srcW = (maxX - minX).coerceAtLeast(1f)
        val srcH = (maxY - minY).coerceAtLeast(1f)
        val scale = minOf(targetBounds.width() / srcW, targetBounds.height() / srcH)
        val offsetX = targetBounds.left + (targetBounds.width() - srcW * scale) / 2f
        val offsetY = targetBounds.top + (targetBounds.height() - srcH * scale) / 2f

        points.forEach { (cmd, pt) ->
            val sx = offsetX + (pt.first - minX) * scale
            val sy = offsetY + (pt.second - minY) * scale
            if (cmd == "M") path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        return path
    }

    fun generateVerifiableContractPdf(
        context: Context,
        contract: ContractRecord,
        signatures: List<ContractSignature>,
        attachments: List<ContractAttachment>,
        auditLogs: List<ContractAuditLog>
    ): File {
        val pdfDir = File(context.cacheDir, "pdfs").apply { mkdirs() }
        val outFile = File(pdfDir, "etafaqna_${contract.inviteCode}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val contentWidth = (pageWidth - margin * 2).toInt()

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 48f

        val greenPaint = Paint().apply { color = Color.parseColor("#597B54") }
        val paperPaint = Paint().apply { color = Color.parseColor("#F6F7F2") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#E0E2DA")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#20221F")
            textSize = 18f
            isFakeBoldText = true
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3F6240")
            textSize = 13f
            isFakeBoldText = true
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#20221F")
            textSize = 11f
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64675F")
            textSize = 9.5f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - 48f) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 48f
            }
        }

        fun drawWrappedText(text: String, paint: TextPaint, indent: Float = 0f, spacingAfter: Float = 8f) {
            if (text.isBlank()) return
            val layout = StaticLayout.Builder.obtain(
                text, 0, text.length, paint, (contentWidth - indent).toInt().coerceAtLeast(100)
            )
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .build()
            ensureSpace(layout.height + spacingAfter)
            canvas.save()
            canvas.translate(margin + indent, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + spacingAfter
        }

        // Header Banner
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + 66f, 12f, 12f, paperPaint)
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + 66f, 12f, 12f, borderPaint)
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12f
            isFakeBoldText = true
        }
        canvas.drawRoundRect(pageWidth - margin - 130f, y + 16f, pageWidth - margin - 16f, y + 48f, 10f, 10f, greenPaint)
        canvas.drawText("اتفقنا · أرشيف موثق", pageWidth - margin - 120f, y + 36f, badgePaint)
        canvas.drawText("حالة العقد: ${contract.statusEnum.displayLabel}", margin + 16f, y + 28f, headingPaint)
        canvas.drawText("كود الدعوة: ${contract.inviteCode}", margin + 16f, y + 48f, mutedPaint)
        y += 84f

        drawWrappedText(contract.title, titlePaint, spacingAfter = 6f)
        drawWrappedText("نوع المستند: ${contract.typeEnum.displayLabel}", headingPaint, spacingAfter = 4f)
        drawWrappedText("المنشئ: ${contract.creatorName} (${contract.creatorEmail})", bodyPaint, spacingAfter = 2f)
        if (contract.invitedPartyName.isNotBlank()) {
            drawWrappedText("الطرف المدعو: ${contract.invitedPartyName}", bodyPaint, spacingAfter = 2f)
        }
        contract.amount?.let { amt ->
            drawWrappedText("المبلغ: ${AgreementFormatters.formatAmount(amt)} ${contract.currency}", bodyPaint, spacingAfter = 2f)
        }
        contract.dueDate?.takeIf { it.isNotBlank() }?.let { due ->
            drawWrappedText("الموعد المحدد: ${AgreementFormatters.formatDate(due)} ($due)", bodyPaint, spacingAfter = 6f)
        }

        drawWrappedText("البصمة الرقمية للعقد (SHA-256): ${contract.snapshotHash}", mutedPaint, spacingAfter = 12f)

        // Terms Section
        drawWrappedText("الشروط والبنود المتفق عليها:", headingPaint, spacingAfter = 6f)
        drawWrappedText(contract.terms.ifBlank { "لا توجد بنود إضافية مكتوبة." }, bodyPaint, spacingAfter = 14f)

        // Signatures Section
        drawWrappedText("التوقيعات الرقمية للأطراف (${signatures.size}):", headingPaint, spacingAfter = 8f)
        val sigStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#20221F")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        if (signatures.isEmpty()) {
            drawWrappedText("لم يتم تسجيل توقيعات بعد.", mutedPaint, spacingAfter = 12f)
        } else {
            signatures.forEach { sig ->
                ensureSpace(92f)
                canvas.drawRoundRect(margin, y, pageWidth - margin, y + 84f, 10f, 10f, paperPaint)
                canvas.drawRoundRect(margin, y, pageWidth - margin, y + 84f, 10f, 10f, borderPaint)
                val sigBox = RectF(pageWidth - margin - 140f, y + 12f, pageWidth - margin - 14f, y + 72f)
                val path = parseSvgPathToAndroidPath(sig.signatureSvgPath, sigBox)
                canvas.drawPath(path, sigStrokePaint)

                val verLabel = buildString {
                    append(
                        if (sig.verificationStatus == "verified_id_selfie") {
                            "توثيق بالهوية والسيلفي"
                        } else {
                            "حساب Google موثق"
                        }
                    )
                    if (sig.phoneVerified && !sig.verifiedPhone.isNullOrBlank()) {
                        append(" · SMS: ${sig.verifiedPhone}")
                    }
                }
                val signedTime = sig.signedAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
                canvas.drawText("${sig.signerName} (${sig.signerEmail})", margin + 14f, y + 24f, bodyPaint)
                canvas.drawText("$verLabel · ${sig.deviceModel}", margin + 14f, y + 42f, mutedPaint)
                canvas.drawText("وقت التوقيع: $signedTime", margin + 14f, y + 58f, mutedPaint)
                canvas.drawText("بصمة التوقيع: ${sig.contractHashAtSigning.take(24)}...", margin + 14f, y + 74f, mutedPaint)
                y += 94f
            }
        }

        // Attachments Section
        if (attachments.isNotEmpty()) {
            y += 6f
            drawWrappedText("المرفقات والمستندات المصورة (${attachments.size}):", headingPaint, spacingAfter = 6f)
            attachments.forEach { att ->
                drawWrappedText(
                    "• ${att.fileName} (${att.mimeType}) — SHA-256: ${att.sha256Hash.take(28)}...",
                    bodyPaint,
                    spacingAfter = 4f
                )
            }
        }

        // Audit Trail Summary
        if (auditLogs.isNotEmpty()) {
            y += 8f
            drawWrappedText("سجل التدقيق الزمني (${auditLogs.size}):", headingPaint, spacingAfter = 6f)
            auditLogs.take(12).forEach { log ->
                val t = log.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
                drawWrappedText("[$t] ${log.actorName}: ${log.summary}", mutedPaint, spacingAfter = 3f)
            }
        }

        y += 10f
        drawWrappedText(
            "إخلاء مسؤولية: هذا المستند صادر من تطبيق «اتفقنا» كأرشيف رقمي موثق بالبصمة الزمنية والرقمية لتنظيم الاتفاقات بين الأطراف، ولا يُعد بديلاً عن التوثيق الرسمي أو الاستشارة القانونية المختصة.",
            mutedPaint,
            spacingAfter = 10f
        )

        doc.finishPage(page)
        FileOutputStream(outFile).use { stream ->
            doc.writeTo(stream)
        }
        doc.close()
        return outFile
    }
}
