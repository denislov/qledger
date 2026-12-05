package com.qmgrjx.ledger.core.capture.ai

import android.util.Base64
import com.qmgrjx.ledger.core.model.AiConfig
import com.qmgrjx.ledger.core.model.Money
import com.qmgrjx.ledger.core.model.TransactionDraft
import com.qmgrjx.ledger.core.model.TransactionSource
import com.qmgrjx.ledger.core.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class AiParsedItem(
    val type: String = "EXPENSE",
    val amount: Double = 0.0,
    val currency: String = "CNY",
    val category: String = "",
    val account: String = "",
    val merchant: String = "",
    val note: String = "",
    val datetime: String = "",
)

/**
 * BYOK OpenAI-compatible AI bookkeeping client supporting:
 * - Natural language / voice-to-text bookkeeping (single or multi-item split)
 * - Receipt photo OCR via Vision API
 * Works with OpenAI, DeepSeek, Qwen, Gemini OpenAI endpoint, SiliconFlow, Ollama, etc.
 */
@Singleton
class AiBookkeepingClient @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) {
    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    suspend fun parseNaturalLanguage(
        inputText: String,
        config: AiConfig,
        accountNames: List<String>,
        categoryNames: List<String>,
        source: TransactionSource = TransactionSource.AI_VOICE,
    ): Result<List<TransactionDraft>> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先在下方配置 AI BaseURL、API Key 和模型名称" }
            val systemPrompt = buildSystemPrompt(accountNames, categoryNames)

            val payload = buildJsonObject {
                put("model", config.model)
                put("temperature", 0.1)
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", inputText)
                        })
                    },
                )
            }
            val content = executeChatCompletion(config, payload)
            parseAiJsonToDrafts(content, source)
        }
    }

    suspend fun parseReceiptImage(
        jpegBytes: ByteArray,
        config: AiConfig,
        accountNames: List<String>,
        categoryNames: List<String>,
    ): Result<List<TransactionDraft>> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "请先配置支持视觉识别的 AI 模型与 API Key" }
            val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            val dataUrl = "data:image/jpeg;base64,$base64"
            val systemPrompt = buildSystemPrompt(accountNames, categoryNames)

            val payload = buildJsonObject {
                put("model", config.model)
                put("temperature", 0.1)
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        add(buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", "请识别这张小票或消费截图中的记账信息，按 JSON 数组格式返回。")
                                    })
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        put("image_url", buildJsonObject { put("url", dataUrl) })
                                    })
                                },
                            )
                        })
                    },
                )
            }
            val content = executeChatCompletion(config, payload)
            parseAiJsonToDrafts(content, TransactionSource.AI_OCR)
        }
    }

    private fun executeChatCompletion(config: AiConfig, payload: JsonObject): String {
        val base = config.baseUrl.trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val body = json.encodeToString(payload).toRequestBody(mediaTypeJson)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey}")
            .post(body)
            .build()

        client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("AI 接口返回 HTTP ${resp.code}: ${raw.take(180)}")
            }
            val root = json.parseToJsonElement(raw).jsonObject
            return root["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")
                ?.jsonObject?.get("content")
                ?.jsonPrimitive?.content
                ?: error("AI 响应中未找到有效内容")
        }
    }

    private fun buildSystemPrompt(accountNames: List<String>, categoryNames: List<String>): String =
        """
        你是专业的中文个人记账解析助手。今天日期是 ${LocalDate.now()}。
        请从用户的自然语言或小票内容中提取 1 到多笔交易，严格只输出纯 JSON 数组（不要任何额外解释文字），格式如下：
        [{"type":"EXPENSE","amount":38.5,"currency":"CNY","category":"餐饮","account":"微信零钱","merchant":"星巴克","note":"拿铁咖啡","datetime":"2026-12-05 14:30"}]
        字段规则：
        - type 仅限 EXPENSE / INCOME / TRANSFER
        - currency 默认 CNY（支持 USD/JPY/HKD/EUR 等）
        - category 优先从以下列表挑选：${categoryNames.take(30).joinToString("、")}
        - account 优先从以下列表挑选：${accountNames.take(15).joinToString("、")}
        - datetime 格式 yyyy-MM-dd HH:mm，未提及时间则留空
        """.trimIndent()

    internal fun parseAiJsonToDrafts(
        rawContent: String,
        source: TransactionSource,
        nowMs: Long = System.currentTimeMillis(),
    ): List<TransactionDraft> {
        val stripped = rawContent
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()

        val jsonText = when {
            stripped.startsWith("[") -> stripped.substring(0, stripped.lastIndexOf(']') + 1)
            stripped.startsWith("{") -> "[${stripped.substring(0, stripped.lastIndexOf('}') + 1)}]"
            stripped.contains("[") && stripped.contains("]") ->
                stripped.substring(stripped.indexOf('['), stripped.lastIndexOf(']') + 1)
            else -> error("未能从 AI 回复中解析出 JSON 数组")
        }

        val items = json.decodeFromString<List<AiParsedItem>>(jsonText)
        val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        return items.mapNotNull { item ->
            val money = Money.parse(item.amount.toString()) ?: return@mapNotNull null
            if (!money.isPositive) return@mapNotNull null
            val txType = runCatching { TransactionType.valueOf(item.type.uppercase()) }
                .getOrDefault(TransactionType.EXPENSE)
            val occurredMs = item.datetime.trim().takeIf { it.isNotEmpty() }?.let { rawDt ->
                runCatching {
                    LocalDateTime.parse(rawDt, dtFmt).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrNull()
            } ?: nowMs

            TransactionDraft(
                typeName = txType.name,
                amountScaled = money.scaled,
                currencyCode = item.currency.uppercase().ifBlank { "CNY" },
                occurredAtEpochMs = occurredMs,
                merchant = item.merchant.trim(),
                note = item.note.trim(),
                suggestedAccountHint = item.account.trim(),
                suggestedCategoryHint = item.category.trim(),
                sourceName = source.name,
                confidence = 0.82f,
            )
        }
    }
}
