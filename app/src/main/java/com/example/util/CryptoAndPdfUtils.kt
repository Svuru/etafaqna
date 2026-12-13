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
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Base64
import com.egycloud.secureid.agreement.AgreementIntegrityEngine
import com.egycloud.secureid.model.AuditTrustSource
import com.egycloud.secureid.qr.QrBitmapCodec
import com.example.data.ContractAttachment
import com.example.data.ContractAuditLog
import com.example.data.ContractRecord
import com.example.data.ContractSignature
import com.example.data.SharedSpace
import com.example.data.SpaceDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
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
    val previewBase64: String?,
    val extractedText: String? = null
)

data class ScannedPdfPage(
    val label: String,
    val bitmap: Bitmap,
    val sha256Hash: String? = null
)

object CryptoAndPdfUtils {

    private val inviteAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    // Invitation codes are bearer secrets. New codes use 24 uniformly random
    // characters from a 32-symbol alphabet (120 bits of entropy).
    fun generateInviteCode(length: Int = 24): String {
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

    fun computeUriSha256Hex(context: Context, uri: Uri): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(16 * 1024)
                var read = stream.read(buffer)
                while (read != -1) {
                    if (read > 0) digest.update(buffer, 0, read)
                    read = stream.read(buffer)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    fun computeDigitalSignatureHash(
        pngBytes: ByteArray,
        svgPath: String,
        contractHash: String,
        signerUid: String
    ): String {
        val pngDigest = sha256Hex(pngBytes)
        val payload = listOf(
            "png=$pngDigest",
            "svg=$svgPath",
            "contract=$contractHash",
            "uid=$signerUid"
        ).joinToString("|")
        return sha256Hex(payload)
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
            val previewBase64 = if (mimeType.contains("pdf", ignoreCase = true) || fileName.endsWith(".pdf", ignoreCase = true)) {
                renderPdfFirstPagePreview(context, rawBytes)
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

    private fun renderPdfFirstPagePreview(context: Context, pdfBytes: ByteArray): String? {
        val tempFile = File(context.cacheDir, "pdf_preview_${System.currentTimeMillis()}.pdf")
        return runCatching {
            tempFile.writeBytes(pdfBytes)
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val maxDim = 720f
                        val scale = minOf(
                            maxDim / page.width.coerceAtLeast(1),
                            maxDim / page.height.coerceAtLeast(1),
                            2f
                        )
                        val width = (page.width * scale).toInt().coerceAtLeast(120)
                        val height = (page.height * scale).toInt().coerceAtLeast(160)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        var quality = 76
                        var jpegBytes: ByteArray
                        do {
                            val out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                            jpegBytes = out.toByteArray()
                            quality -= 12
                        } while (jpegBytes.size > 65_000 && quality >= 30)
                        bitmap.recycle()
                        Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                    }
                }
            }
        }.also {
            runCatching { tempFile.delete() }
        }.getOrNull()
    }

    fun renderPdfPagesToBitmaps(context: Context, uri: Uri, maxPages: Int = 4): List<Bitmap> {
        val tempFile = File(context.cacheDir, "pdf_ocr_${System.currentTimeMillis()}.pdf")
        return runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return emptyList()
            tempFile.writeBytes(rawBytes)
            val bitmaps = mutableListOf<Bitmap>()
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages.coerceAtLeast(1))
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val maxDim = 1280f
                            val scale = minOf(
                                maxDim / page.width.coerceAtLeast(1),
                                maxDim / page.height.coerceAtLeast(1),
                                2f
                            )
                            val width = (page.width * scale).toInt().coerceAtLeast(240)
                            val height = (page.height * scale).toInt().coerceAtLeast(320)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bitmap)
                        }
                    }
                }
            }
            bitmaps
        }.also {
            runCatching { tempFile.delete() }
        }.getOrDefault(emptyList())
    }

    fun decodePreviewBitmap(previewBase64: String?): Bitmap? {
        if (previewBase64.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(previewBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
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
    ): File = generateFormalPrintableContractPdf(
        context = context,
        contract = contract,
        signatures = signatures,
        attachments = attachments,
        auditLogs = auditLogs,
        sharedSpace = null
    )

    fun generateFormalPrintableContractPdf(
        context: Context,
        contract: ContractRecord,
        signatures: List<ContractSignature>,
        attachments: List<ContractAttachment>,
        auditLogs: List<ContractAuditLog>,
        sharedSpace: SharedSpace? = null
    ): File {
        val pdfDir = File(context.cacheDir, "pdfs").apply { mkdirs() }
        val safeCode = contract.inviteCode.ifBlank { contract.id.take(8) }
        val outFile = File(pdfDir, "etafaqna_formal_${safeCode}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val frameInset = 22f
        val margin = 38f
        val contentWidth = (pageWidth - margin * 2).toInt()
        val footerReserved = 46f

        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val generatedTimestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val greenFill = Paint().apply { color = Color.parseColor("#3F6240") }
        val accentTint = Paint().apply { color = Color.parseColor("#EFF3E9") }
        val paperPaint = Paint().apply { color = Color.parseColor("#F8F9F5") }
        val whitePaint = Paint().apply { color = Color.WHITE }
        val outerBorderPaint = Paint().apply {
            color = Color.parseColor("#C7CEC1")
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#D9DDD3")
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#E3E6DE")
            strokeWidth = 0.8f
        }

        val docTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B1D1A")
            textSize = 16.5f
            isFakeBoldText = true
        }
        val sectionTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2F4E30")
            textSize = 12f
            isFakeBoldText = true
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222520")
            textSize = 10f
        }
        val bodyBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D201B")
            textSize = 10f
            isFakeBoldText = true
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5E625A")
            textSize = 8.6f
        }
        val monoMutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B4E47")
            textSize = 8.1f
        }
        val whiteBadgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.5f
            isFakeBoldText = true
        }

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 38f

        fun drawPageChrome() {
            canvas.drawRoundRect(
                frameInset,
                frameInset,
                pageWidth - frameInset,
                pageHeight - frameInset,
                8f,
                8f,
                outerBorderPaint
            )
        }

        fun buildRtlLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(40))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setLineSpacing(2f, 1.15f)
                .build()
        }

        fun finishCurrentPageWithFooter() {
            val fy = pageHeight - frameInset - 22f
            canvas.drawLine(margin, fy - 4f, pageWidth - margin, fy - 4f, dividerPaint)
            val footerText = "اتفقنا · وثيقة رسمية من Firestore | العقد: ${contract.id.take(14)} | الكود: ${contract.inviteCode} | صفحة $pageNumber"
            val fl = buildRtlLayout(footerText, monoMutedPaint, contentWidth)
            canvas.save()
            canvas.translate(margin, fy)
            fl.draw(canvas)
            canvas.restore()
            doc.finishPage(page)
        }

        fun startNextPage() {
            finishCurrentPageWithFooter()
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            drawPageChrome()
            y = 38f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - footerReserved) {
                startNextPage()
            }
        }

        fun drawRtlText(
            text: String,
            paint: TextPaint,
            leftX: Float = margin,
            width: Int = contentWidth,
            spacingAfter: Float = 6f
        ) {
            if (text.isBlank()) return
            val layout = buildRtlLayout(text, paint, width)
            ensureSpace(layout.height + spacingAfter)
            canvas.save()
            canvas.translate(leftX, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + spacingAfter
        }

        fun drawSectionHeader(title: String) {
            ensureSpace(28f)
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + 22f, 6f, 6f, accentTint)
            val layout = buildRtlLayout(title, sectionTitlePaint, contentWidth - 16)
            canvas.save()
            canvas.translate(margin + 8f, y + ((22f - layout.height) / 2f).coerceAtLeast(2f))
            layout.draw(canvas)
            canvas.restore()
            y += 28f
        }

        fun drawMetadataRows(rows: List<Pair<String, String>>) {
            rows.forEach { (label, value) ->
                val cleanValue = value.ifBlank { "—" }
                val line = "$label: $cleanValue"
                val layout = buildRtlLayout(line, bodyPaint, contentWidth - 18)
                val boxH = layout.height + 10f
                ensureSpace(boxH + 2f)
                canvas.drawRect(margin, y, pageWidth - margin, y + boxH, paperPaint)
                canvas.drawRect(margin, y, pageWidth - margin, y + boxH, borderPaint)
                canvas.save()
                canvas.translate(margin + 9f, y + 5f)
                layout.draw(canvas)
                canvas.restore()
                y += boxH
            }
            y += 10f
        }

        drawPageChrome()

        // Formal Header Block
        val headerH = 78f
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + headerH, 10f, 10f, paperPaint)
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + headerH, 10f, 10f, borderPaint)
        canvas.drawRoundRect(margin + 12f, y + 12f, pageWidth - margin - 12f, y + 36f, 6f, 6f, greenFill)
        val bannerLayout = buildRtlLayout(
            "اتفقنا — مستند عقد رقمي رسمي قابل للطباعة والتحقق (${contract.statusEnum.displayLabel})",
            whiteBadgePaint,
            contentWidth - 36
        )
        canvas.save()
        canvas.translate(margin + 18f, y + 17f)
        bannerLayout.draw(canvas)
        canvas.restore()

        val subHeaderLayout = buildRtlLayout(
            "معرّف العقد: ${contract.id}   ·   كود الدعوة: ${contract.inviteCode}   ·   تاريخ الطباعة: $generatedTimestamp",
            monoMutedPaint,
            contentWidth - 28
        )
        canvas.save()
        canvas.translate(margin + 14f, y + 44f)
        subHeaderLayout.draw(canvas)
        canvas.restore()
        y += headerH + 14f

        drawRtlText(contract.title, docTitlePaint, spacingAfter = 10f)

        // Section 1: Core Contract Metadata
        drawSectionHeader("١. البيانات الأساسية والوصفية للعقد (Firestore Metadata)")
        val createdStr = contract.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
        val updatedStr = contract.updatedAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
        val dueStr = contract.dueDate?.takeIf { it.isNotBlank() }?.let {
            val formatted = AgreementFormatters.formatDate(it)
            if (formatted.isNotBlank()) "$formatted ($it)" else it
        } ?: "غير محدد"
        val spaceLabel = sharedSpace?.let { "${it.title} (${it.id})" }
            ?: contract.spaceId?.takeIf { it.isNotBlank() }
            ?: "عقد ثنائي مستقل"

        val refCode = contract.authenticityRefCode?.takeIf { it.isNotBlank() }
            ?: AgreementIntegrityEngine.generateAuthenticityRefCode(contract.id, contract.snapshotHash)
        val rpBaseUrl = runCatching { com.example.BuildConfig.SECURE_ID_RP_BASE_URL }.getOrDefault("")
        val verifyUrl = com.egycloud.secureid.model.AgreementAuthenticityProof(
            refCode = refCode,
            snapshotHash = contract.snapshotHash
        ).buildVerifyUrl(rpBaseUrl)
        val qrBitmap = QrBitmapCodec.encodeToBitmap(verifyUrl, sizePx = 220)

        drawMetadataRows(
            listOf(
                "نوع العقد" to contract.typeEnum.displayLabel,
                "حالة العقد" to contract.statusEnum.displayLabel,
                "المساحة المشتركة" to spaceLabel,
                "المبلغ والعملة" to (contract.amount?.let { "${AgreementFormatters.formatAmount(it)} ${contract.currency}" } ?: "غير محدد"),
                "موعد السداد / التنفيذ" to dueStr,
                "الموافقة الصريحة (Secure ID)" to if (contract.requireFreshApproval) "مطلوبة بمصادقة حديثة على الإصدار رقم ${contract.effectiveVersion}" else "غير مطلوبة لهذا العقد",
                "كود التحقق المرجعي (Authenticity Ref)" to refCode,
                "إصدار العقد" to "الإصدار ${contract.effectiveVersion}",
                "تاريخ الإنشاء" to createdStr,
                "آخر تحديث في السجل" to updatedStr,
                "عدد التوقيعات / المرفقات" to "${signatures.size} توقيعات · ${attachments.size} مرفقات",
                "بصمة محتوى العقد (SHA-256)" to contract.snapshotHash
            )
        )

        if (qrBitmap != null) {
            val qrCardH = 92f
            ensureSpace(qrCardH + 10f)
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + qrCardH, 8f, 8f, accentTint)
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + qrCardH, 8f, 8f, borderPaint)
            val qrRect = RectF(margin + 10f, y + 8f, margin + 86f, y + 84f)
            canvas.drawBitmap(qrBitmap, null, qrRect, null)
            val qrInfoText = "رمز التحقق من صحة ووثوقية العقد (Egy Cloud Secure ID)\n" +
                "الكود المرجعي: $refCode · الإصدار: ${contract.effectiveVersion}\n" +
                "امسح الرمز داخل «اتفقنا» لمطابقة بصمة SHA-256 دون كشف أي بيانات شخصية.\n" +
                verifyUrl
            val qrLayout = buildRtlLayout(qrInfoText, monoMutedPaint, contentWidth - 108)
            canvas.save()
            canvas.translate(margin + 96f, y + 10f)
            qrLayout.draw(canvas)
            canvas.restore()
            y += qrCardH + 12f
            runCatching { if (!qrBitmap.isRecycled) qrBitmap.recycle() }
        }

        // Section 2: Contracting Parties
        drawSectionHeader("٢. بيانات الأطراف المشاركين")
        drawMetadataRows(
            listOf(
                "منشئ العقد" to "${contract.creatorName} (${contract.creatorEmail}) · UID: ${contract.creatorId}",
                "الطرف المدعو" to listOfNotNull(
                    contract.invitedPartyName.takeIf { it.isNotBlank() },
                    contract.invitedPartyContact.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { "لم يُسجل اسم مسبقًا" },
                "معرّفات الأعضاء المصرح لهم" to contract.memberUids.joinToString(" , ")
            )
        )

        // Section 3: Terms
        drawSectionHeader("٣. البنود والشروط المتفق عليها")
        val termsText = contract.terms.ifBlank { "لا توجد بنود إضافية مكتوبة." }
        val termsLayout = buildRtlLayout(termsText, bodyPaint, contentWidth - 20)
        val termsH = termsLayout.height + 18f
        if (termsH <= pageHeight - footerReserved - y) {
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + termsH, 8f, 8f, paperPaint)
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + termsH, 8f, 8f, borderPaint)
            canvas.save()
            canvas.translate(margin + 10f, y + 9f)
            termsLayout.draw(canvas)
            canvas.restore()
            y += termsH + 12f
        } else {
            drawRtlText(termsText, bodyPaint, leftX = margin + 6f, width = contentWidth - 12, spacingAfter = 12f)
        }

        // Section 4: Digital Signatures & Cryptographic Proofs
        drawSectionHeader("٤. التوقيعات الرقمية وبيانات التوثيق (${signatures.size})")
        val sigStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D201B")
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        if (signatures.isEmpty()) {
            drawRtlText("لم يتم تسجيل توقيعات رقمية على هذا العقد حتى الآن.", mutedPaint, spacingAfter = 12f)
        } else {
            signatures.forEachIndexed { index, sig ->
                val verLabel = buildString {
                    append(
                        if (sig.verificationStatus == "verified_id_selfie") {
                            "هوية شخصية + سيلفي حي"
                        } else {
                            "حساب Google موثق"
                        }
                    )
                    if (sig.phoneVerified && !sig.verifiedPhone.isNullOrBlank()) {
                        append(" · هاتف موثق: ${sig.verifiedPhone}")
                    }
                }
                val signedTime = sig.signedAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
                val sigHashFull = sig.signatureHash.ifBlank { sig.contractHashAtSigning }
                val proofHashLine = sig.verificationProofHash?.takeIf { it.isNotBlank() }?.let {
                    "\nبصمة التحقق: $it"
                }.orEmpty()
                val infoText = buildString {
                    append("الموقّع #${index + 1}: ${sig.signerName} (${sig.signerEmail})\n")
                    append("الدور: ${sig.role} · UID: ${sig.userId}\n")
                    append("التوثيق: $verLabel\n")
                    append("الجهاز: ${sig.deviceModel} · وقت التوقيع: $signedTime · قبول الشروط: ${if (sig.acceptedTerms) "نعم" else "لا"}\n")
                    append("بصمة التوقيع SHA-256: $sigHashFull\n")
                    append("بصمة العقد وقت التوقيع: ${sig.contractHashAtSigning}")
                    append(proofHashLine)
                }
                val textWidth = contentWidth - 166
                val infoLayout = buildRtlLayout(infoText, monoMutedPaint, textWidth)
                val cardH = maxOf(infoLayout.height + 20f, 102f)
                ensureSpace(cardH + 8f)

                canvas.drawRoundRect(margin, y, pageWidth - margin, y + cardH, 8f, 8f, paperPaint)
                canvas.drawRoundRect(margin, y, pageWidth - margin, y + cardH, 8f, 8f, borderPaint)

                val sigBox = RectF(pageWidth - margin - 144f, y + 10f, pageWidth - margin - 10f, y + 84f)
                canvas.drawRoundRect(sigBox, 6f, 6f, whitePaint)
                canvas.drawRoundRect(sigBox, 6f, 6f, borderPaint)

                val sigBitmap = sig.signatureImageBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                }
                if (sigBitmap != null) {
                    val dest = fitInsideRect(sigBitmap.width, sigBitmap.height, sigBox, 4f)
                    canvas.drawBitmap(sigBitmap, null, dest, null)
                } else {
                    val path = parseSvgPathToAndroidPath(sig.signatureSvgPath, sigBox)
                    canvas.drawPath(path, sigStrokePaint)
                }

                canvas.save()
                canvas.translate(margin + 10f, y + 10f)
                infoLayout.draw(canvas)
                canvas.restore()
                y += cardH + 8f
            }
        }

        // Section 5: Attached Documents & Full Metadata
        drawSectionHeader("٥. المستندات المرفقة والبيانات الوصفية الكاملة (${attachments.size})")
        if (attachments.isEmpty()) {
            drawRtlText("لا توجد مستندات مرفقة بهذا العقد.", mutedPaint, spacingAfter = 12f)
        } else {
            attachments.forEachIndexed { index, att ->
                val uploadedAt = att.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
                val thumb = att.previewBase64?.takeIf { it.isNotBlank() }?.let { b64 ->
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                }
                val metaText = buildString {
                    append("مرفق #${index + 1}: ${att.fileName}\n")
                    append("المعرّف: ${att.id} · النوع: ${att.mimeType} · الحجم: ${att.sizeBytes} بايت (${(att.sizeBytes / 1024).coerceAtLeast(1)} KB)\n")
                    append("رفع بواسطة: ${att.uploadedByName} (${att.uploadedByUid}) · بتاريخ: $uploadedAt\n")
                    append("SHA-256: ${att.sha256Hash}")
                }
                val textW = if (thumb != null) contentWidth - 116 else contentWidth - 20
                val metaLayout = buildRtlLayout(metaText, monoMutedPaint, textW)
                val cardH = maxOf(metaLayout.height + 18f, if (thumb != null) 96f else 56f)
                ensureSpace(cardH + 8f)

                canvas.drawRoundRect(margin, y, pageWidth - margin, y + cardH, 8f, 8f, paperPaint)
                canvas.drawRoundRect(margin, y, pageWidth - margin, y + cardH, 8f, 8f, borderPaint)

                if (thumb != null) {
                    val thumbBox = RectF(pageWidth - margin - 98f, y + 8f, pageWidth - margin - 10f, y + cardH - 8f)
                    canvas.drawRoundRect(thumbBox, 5f, 5f, whitePaint)
                    canvas.drawRoundRect(thumbBox, 5f, 5f, borderPaint)
                    val dest = fitInsideRect(thumb.width, thumb.height, thumbBox, 3f)
                    canvas.drawBitmap(thumb, null, dest, null)
                }

                canvas.save()
                canvas.translate(margin + 10f, y + 9f)
                metaLayout.draw(canvas)
                canvas.restore()
                y += cardH + 8f
            }
        }

        // Section 6: Complete Audit Trail
        drawSectionHeader("٦. سجل التدقيق الزمني الكامل (${auditLogs.size})")
        if (auditLogs.isEmpty()) {
            drawRtlText("لا توجد أحداث تدقيق مسجلة.", mutedPaint, spacingAfter = 12f)
        } else {
            auditLogs.forEach { log ->
                val t = log.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "—"
                val originLabel = AuditTrustSource.displayLabelAr(log.trustSource)
                val readOnlyFlag = AuditTrustSource.readOnlyFlagLabelAr(log.trustSource)?.let { " · $it" }.orEmpty()
                val logLine = "[$t] [$originLabel$readOnlyFlag] (${log.action}) ${log.actorName} [${log.actorUid.take(10)}]: ${log.summary} · الجهاز: ${log.deviceInfo} · Hash: ${log.snapshotHash.take(20)}..."
                drawRtlText(logLine, monoMutedPaint, leftX = margin + 4f, width = contentWidth - 8, spacingAfter = 4f)
            }
        }

        // Formal Attestation & Disclaimer
        y += 8f
        val disclaimerText =
            "إقرار وتنويه: أُنشئت هذه النسخة الرسمية القابلة للطباعة من البيانات المحفوظة في سجل Firestore بتطبيق «اتفقنا» وتشمل البصمات الرقمية (SHA-256) والبيانات الوصفية الكاملة للمرفقات وسجل التدقيق الزمني. يُعد هذا المستند أرشيفًا رقميًا موثقًا ولا يغني بمفرده عن التوثيق القانوني الرسمي أمام الجهات المختصة."
        val discLayout = buildRtlLayout(disclaimerText, mutedPaint, contentWidth - 18)
        val discH = discLayout.height + 16f
        ensureSpace(discH + 6f)
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + discH, 8f, 8f, accentTint)
        canvas.drawRoundRect(margin, y, pageWidth - margin, y + discH, 8f, 8f, borderPaint)
        canvas.save()
        canvas.translate(margin + 9f, y + 8f)
        discLayout.draw(canvas)
        canvas.restore()
        y += discH + 8f

        finishCurrentPageWithFooter()
        FileOutputStream(outFile).use { stream ->
            doc.writeTo(stream)
        }
        doc.close()
        return outFile
    }

    private fun fitInsideRect(srcW: Int, srcH: Int, bounds: RectF, padding: Float): RectF {
        val availW = (bounds.width() - padding * 2).coerceAtLeast(1f)
        val availH = (bounds.height() - padding * 2).coerceAtLeast(1f)
        val scale = minOf(availW / srcW.coerceAtLeast(1), availH / srcH.coerceAtLeast(1))
        val drawW = srcW * scale
        val drawH = srcH * scale
        val left = bounds.left + padding + (availW - drawW) / 2f
        val top = bounds.top + padding + (availH - drawH) / 2f
        return RectF(left, top, left + drawW, top + drawH)
    }

    fun generateScannedImagesPdf(
        context: Context,
        title: String,
        pages: List<ScannedPdfPage>,
        subtitle: String? = null
    ): File {
        require(pages.isNotEmpty()) { "Cannot generate PDF from an empty list of scanned images." }

        val dir = File(context.cacheDir, "scanned_pdfs").apply { mkdirs() }
        val cleanBaseName = title.trim()
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "contract_scan" }
        val outFile = File(dir, "${cleanBaseName}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 28f

        val bgPaint = Paint().apply { color = Color.WHITE }
        val headerBgPaint = Paint().apply { color = Color.parseColor("#EEF5EC") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#D4DCD0")
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D241C")
            textSize = 13.5f
            isFakeBoldText = true
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#546252")
            textSize = 9.5f
        }
        val monoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6D786B")
            textSize = 8f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val timeStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val totalPages = pages.size

        pages.forEachIndexed { index, pageItem ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)

            // Header bar
            val headerRect = RectF(margin, margin, pageWidth - margin, margin + 52f)
            canvas.drawRoundRect(headerRect, 8f, 8f, headerBgPaint)
            canvas.drawRoundRect(headerRect, 8f, 8f, borderPaint)

            val headerTitle = title.trim().ifBlank { "مستند ممسوح ضوئيًا — اتفقنا" }
            val titleLayout = StaticLayout.Builder
                .obtain(headerTitle, 0, headerTitle.length, titlePaint, (headerRect.width() - 24f).toInt())
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(1)
                .build()
            canvas.save()
            canvas.translate(headerRect.left + 12f, headerRect.top + 8f)
            titleLayout.draw(canvas)
            canvas.restore()

            val subLine = buildString {
                append("صفحة ${index + 1} من $totalPages")
                if (pageItem.label.isNotBlank()) append(" · ${pageItem.label}")
                if (!subtitle.isNullOrBlank()) append(" · $subtitle")
            }
            val subLayout = StaticLayout.Builder
                .obtain(subLine, 0, subLine.length, metaPaint, (headerRect.width() - 24f).toInt())
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(1)
                .build()
            canvas.save()
            canvas.translate(headerRect.left + 12f, headerRect.top + 30f)
            subLayout.draw(canvas)
            canvas.restore()

            // Image canvas area
            val imageFrame = RectF(
                margin,
                headerRect.bottom + 12f,
                pageWidth - margin,
                pageHeight - margin - 26f
            )
            canvas.drawRoundRect(imageFrame, 6f, 6f, bgPaint)
            canvas.drawRoundRect(imageFrame, 6f, 6f, borderPaint)

            val destRect = fitInsideRect(
                srcW = pageItem.bitmap.width,
                srcH = pageItem.bitmap.height,
                bounds = imageFrame,
                padding = 8f
            )
            canvas.drawBitmap(pageItem.bitmap, null, destRect, bitmapPaint)

            // Footer line
            val hashSuffix = pageItem.sha256Hash?.takeIf { it.isNotBlank() }?.let { " · SHA-256: ${it.take(18)}…" }.orEmpty()
            val footerText = "اتفقنا — ملف PDF موحّد · $timeStr$hashSuffix"
            canvas.drawText(footerText, margin + 4f, pageHeight - margin - 6f, monoPaint)

            doc.finishPage(page)
        }

        FileOutputStream(outFile).use { stream ->
            doc.writeTo(stream)
        }
        doc.close()
        return outFile
    }

    fun generateScannedPdfFromAttachments(
        context: Context,
        title: String,
        attachments: List<ContractAttachment>
    ): File? {
        val pages = attachments.mapNotNull { att ->
            val bmp = decodePreviewBitmap(att.previewBase64) ?: return@mapNotNull null
            ScannedPdfPage(
                label = att.fileName,
                bitmap = bmp,
                sha256Hash = att.sha256Hash
            )
        }
        if (pages.isEmpty()) return null
        return try {
            generateScannedImagesPdf(
                context = context,
                title = title,
                pages = pages,
                subtitle = "${pages.size} مستندات مرفقة"
            )
        } finally {
            pages.forEach { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
        }
    }

    fun generateScannedPdfFromSpaceDocs(
        context: Context,
        title: String,
        docs: List<SpaceDocument>
    ): File? {
        val pages = docs.mapNotNull { doc ->
            val bmp = decodePreviewBitmap(doc.previewBase64) ?: return@mapNotNull null
            ScannedPdfPage(
                label = doc.title.ifBlank { doc.fileName },
                bitmap = bmp,
                sha256Hash = doc.sha256Hash
            )
        }
        if (pages.isEmpty()) return null
        return try {
            generateScannedImagesPdf(
                context = context,
                title = title,
                pages = pages,
                subtitle = "${pages.size} مستندات ممسوحة"
            )
        } finally {
            pages.forEach { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
        }
    }

    fun processScannedPdfFile(
        context: Context,
        pdfFile: File,
        title: String,
        extractedText: String? = null
    ): ProcessedAttachment {
        val bytes = pdfFile.readBytes()
        val hash = sha256Hex(bytes)
        val previewBmp = runCatching {
            renderPdfPagesToBitmaps(context, Uri.fromFile(pdfFile), maxPages = 1).firstOrNull()
        }.getOrNull()
        val previewB64 = previewBmp?.let { bmp ->
            try {
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 76, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                runCatching { if (!bmp.isRecycled) bmp.recycle() }
            }
        }
        val cleanName = title.trim()
            .takeIf { it.isNotBlank() }
            ?.let { if (it.endsWith(".pdf", ignoreCase = true)) it else "${it.take(80)}.pdf" }
            ?: pdfFile.name
        return ProcessedAttachment(
            fileName = cleanName,
            mimeType = "application/pdf",
            sizeBytes = bytes.size.toLong(),
            sha256Hash = hash,
            previewBase64 = previewB64,
            extractedText = extractedText
        )
    }

    fun printPdfDocument(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                runCatching {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                }.onSuccess {
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }.onFailure { err ->
                    callback.onWriteFailed(err.message)
                }
            }
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        printManager.print(jobName, adapter, attrs)
    }
}
