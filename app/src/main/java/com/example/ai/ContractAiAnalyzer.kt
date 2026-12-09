package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import org.json.JSONObject

@Serializable
data class AiKeyDate(
    val label: String,
    val date: String,
    val significance: String
)

@Serializable
data class AiKeyAmount(
    val label: String,
    val amountText: String,
    val partyOrDirection: String
)

@Serializable
data class AiObligationItem(
    val id: String,
    val partyRole: String,
    val description: String,
    val dueDate: String? = null,
    val priority: String = "MEDIUM",
    val completed: Boolean = false
)

@Serializable
data class AiSummaryResult(
    val summary: String,
    val keyDates: List<AiKeyDate> = emptyList(),
    val keyAmounts: List<AiKeyAmount> = emptyList(),
    val obligations: List<AiObligationItem> = emptyList(),
    val sourceHash: String = "",
    val analyzedAtMillis: Long = System.currentTimeMillis()
)

sealed interface AiAnalysisUiState {
    data object Idle : AiAnalysisUiState
    data object Loading : AiAnalysisUiState
    data class Success(val result: AiSummaryResult) : AiAnalysisUiState
    data class Error(val message: String) : AiAnalysisUiState
}

class ContractAiAnalyzer {

    companion object {
        private const val TAG = "ContractAiAnalyzer"
        private const val MODEL_NAME = "gemini-3.8-flash"
        private const val INFERENCE_TIMEOUT_MS = 60_000L
    }

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(
                description = "Concise executive Arabic summary (2-4 sentences) covering parties, purpose, amounts, and core commitments"
            ),
            "keyDates" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Arabic label for the date, e.g. موعد السداد"),
                        "date" to Schema.string(description = "Normalized date string or timeframe from document"),
                        "significance" to Schema.string(description = "Short explanation of why this date matters")
                    )
                ),
                description = "Key dates extracted from the contract or scanned documents"
            ),
            "keyAmounts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Arabic label for the financial item"),
                        "amountText" to Schema.string(description = "Exact amount and currency"),
                        "partyOrDirection" to Schema.string(description = "Who pays whom or payment condition")
                    )
                ),
                description = "Financial amounts, installments, deposits, or penalties mentioned"
            ),
            "obligations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "partyRole" to Schema.string(description = "Responsible party in Arabic (e.g. الطرف الأول / المدين / المؤجر)"),
                        "description" to Schema.string(description = "Clear actionable obligation item in Arabic"),
                        "dueDate" to Schema.string(description = "Optional due date or timeframe", nullable = true),
                        "priority" to Schema.enumeration(
                            values = listOf("HIGH", "MEDIUM", "LOW"),
                            description = "Obligation urgency"
                        )
                    ),
                    optionalProperties = listOf("dueDate")
                ),
                description = "Actionable checklist of obligations extracted from the agreement and scanned documents"
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = analysisSchema
                temperature = 0.2f
            }
        )
    }

    suspend fun analyzeAgreementOrDocument(
        title: String,
        bodyText: String,
        ocrTexts: List<String>,
        metadataSummary: String,
        previewBitmap: Bitmap? = null,
        sourceHash: String = ""
    ): Result<AiSummaryResult> {
        return try {
            val prompt = buildString {
                appendLine("أنت محلل عقود ومستندات قانونية ومالية دقيق لتطبيق «اتفقنا».")
                appendLine("حلل البيانات والنصوص المستخرجة بالمسح الضوئي (OCR) والصورة المرفقة إن وجدت، واستخرج:")
                appendLine("1) ملخصًا تنفيذيًا واضحًا بالعربية الفصحى المبسطة.")
                appendLine("2) جميع التواريخ المهمة (keyDates).")
                appendLine("3) جميع المبالغ والدفعات والالتزامات المالية (keyAmounts).")
                appendLine("4) قائمة مهام والتزامات عملية قابلة للمتابعة (obligations).")
                appendLine("اعتمد فقط على المعلومات الموجودة ولا تختلق أرقامًا أو تواريخ غير مذكورة.")
                appendLine()
                appendLine("العنوان: ${title.trim()}")
                if (metadataSummary.isNotBlank()) {
                    appendLine("البيانات الوصفية: ${metadataSummary.trim()}")
                }
                if (bodyText.isNotBlank()) {
                    appendLine("نص البنود والشروط:")
                    appendLine(bodyText.trim().take(6000))
                }
                val joinedOcr = ocrTexts.filter { it.isNotBlank() }.joinToString("\n---\n")
                if (joinedOcr.isNotBlank()) {
                    appendLine("نصوص مستخرجة من المستندات الممسوحة ضوئيًا (ML Kit OCR):")
                    appendLine(joinedOcr.take(8000))
                }
            }

            val response = withTimeout(INFERENCE_TIMEOUT_MS) {
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    model.generateContent(
                        content {
                            image(previewBitmap)
                            text(prompt)
                        }
                    )
                } else {
                    model.generateContent(prompt)
                }
            }

            val jsonText = response.text?.takeIf { it.isNotBlank() }
                ?: return Result.failure(IllegalStateException("أعاد نموذج الذكاء الاصطناعي استجابة فارغة."))

            val parsed = parseStructuredResponse(jsonText, sourceHash)
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI summary analysis timed out", e)
            Result.failure(
                IllegalStateException("استغرق تحليل الذكاء الاصطناعي أكثر من 60 ثانية. يرجى المحاولة مرة أخرى.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI analysis failed", e)
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "تعذر تحليل المستند بالذكاء الاصطناعي حاليًا.")
            )
        }
    }

    private fun parseStructuredResponse(rawJson: String, sourceHash: String): AiSummaryResult {
        val json = JSONObject(rawJson)
        val summary = json.optString("summary").trim().ifBlank { "تم تحليل المستند." }

        val datesArr = json.optJSONArray("keyDates")
        val keyDates = buildList {
            if (datesArr != null) {
                for (i in 0 until datesArr.length()) {
                    val obj = datesArr.optJSONObject(i) ?: continue
                    val label = obj.optString("label").trim()
                    val date = obj.optString("date").trim()
                    val significance = obj.optString("significance").trim()
                    if (label.isNotBlank() || date.isNotBlank()) {
                        add(AiKeyDate(label = label.ifBlank { "تاريخ" }, date = date.ifBlank { "غير محدد" }, significance = significance))
                    }
                }
            }
        }

        val amountsArr = json.optJSONArray("keyAmounts")
        val keyAmounts = buildList {
            if (amountsArr != null) {
                for (i in 0 until amountsArr.length()) {
                    val obj = amountsArr.optJSONObject(i) ?: continue
                    val label = obj.optString("label").trim()
                    val amountText = obj.optString("amountText").trim()
                    val party = obj.optString("partyOrDirection").trim()
                    if (label.isNotBlank() || amountText.isNotBlank()) {
                        add(
                            AiKeyAmount(
                                label = label.ifBlank { "مبلغ" },
                                amountText = amountText.ifBlank { "—" },
                                partyOrDirection = party
                            )
                        )
                    }
                }
            }
        }

        val obligationsArr = json.optJSONArray("obligations")
        val obligations = buildList {
            if (obligationsArr != null) {
                for (i in 0 until obligationsArr.length()) {
                    val obj = obligationsArr.optJSONObject(i) ?: continue
                    val description = obj.optString("description").trim()
                    if (description.isBlank()) continue
                    val partyRole = obj.optString("partyRole").trim().ifBlank { "الأطراف" }
                    val dueDate = if (obj.isNull("dueDate")) null else obj.optString("dueDate").trim().takeIf { it.isNotBlank() && it != "null" }
                    val priority = obj.optString("priority").trim().uppercase().takeIf { it in setOf("HIGH", "MEDIUM", "LOW") } ?: "MEDIUM"
                    add(
                        AiObligationItem(
                            id = "ob_${i + 1}",
                            partyRole = partyRole,
                            description = description,
                            dueDate = dueDate,
                            priority = priority,
                            completed = false
                        )
                    )
                }
            }
        }

        return AiSummaryResult(
            summary = summary,
            keyDates = keyDates,
            keyAmounts = keyAmounts,
            obligations = obligations,
            sourceHash = sourceHash,
            analyzedAtMillis = System.currentTimeMillis()
        )
    }
}
