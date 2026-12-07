package com.zelife.android.voice

import com.zelife.android.data.model.Formatters
import com.zelife.android.data.model.RepeatRule
import com.zelife.android.data.model.TodoPriority
import com.zelife.android.data.model.TransactionType
import com.zelife.android.data.model.VaultCategory
import com.zelife.android.data.model.VoiceApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

/**
 * OpenAI-compatible LLM intent extractor for future cloud Voice/LLM API integration.
 * Uses pure Android HttpURLConnection + org.json so there are zero extra SDK dependencies.
 */
class OpenAiCompatibleIntentProvider : RemoteIntentProvider {
    override suspend fun parseIntent(
        transcript: String,
        config: VoiceApiConfig
    ): Result<ParsedVoiceIntent> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.enabled && config.apiKey.isNotBlank() && config.baseUrl.isNotBlank()) {
                "Voice API is not configured"
            }
            val endpoint = config.baseUrl.trimEnd('/') + "/chat/completions"
            val nowIso = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)

            val systemPrompt = """
                你是「zelife」移动端后端意图路由器。当前本地时间：$nowIso 。
                将用户的中文语音文本解析为严格 JSON 对象（不要输出 Markdown 代码块）：
                - 待办提醒: {"action":"todo","title":"...","remind_iso":"YYYY-MM-DDTHH:MM" 或 null,"repeat":"NONE|DAILY|WEEKDAYS|WEEKLY"}
                - 资金记账: {"action":"finance","type":"EXPENSE|INCOME","amount_yuan":38.5,"category":"餐饮","account_hint":"支付宝","note":"..."}
                - 密码本: {"action":"vault","service":"GitHub","username":"...","password":"...","category":"COMMON|FINANCE|WORK|SERVER|SOCIAL"}
                - 睡眠: {"action":"sleep","bed_iso":"YYYY-MM-DDTHH:MM","wake_iso":"YYYY-MM-DDTHH:MM","quality":4,"note":"..."}
            """.trimIndent()

            val payload = JSONObject().apply {
                put("model", config.llmModel.ifBlank { "gpt-4o-mini" })
                put("temperature", 0.1)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", transcript))
                    }
                )
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(code in 200..299) { "HTTP $code: $body" }

            val content = JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            decodeJsonToIntent(JSONObject(content), transcript)
        }
    }

    internal fun decodeJsonToIntent(
        json: JSONObject,
        rawTranscript: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ParsedVoiceIntent {
        return when (json.optString("action").lowercase()) {
            "todo" -> {
                val title = json.optString("title").ifBlank { rawTranscript }
                val remindIso = json.optString("remind_iso").takeIf { it.isNotBlank() && it != "null" }
                val remindMillis = remindIso?.let {
                    runCatching {
                        LocalDateTime.parse(it).atZone(zoneId).toInstant().toEpochMilli()
                    }.getOrNull()
                }
                val repeat = RepeatRule.fromName(json.optString("repeat"))
                ParsedVoiceIntent.CreateTodo(
                    title = title,
                    notes = "AI 语音解析：$rawTranscript",
                    remindAtMillis = remindMillis,
                    repeatRule = repeat,
                    priority = TodoPriority.NORMAL,
                    summaryTitle = "创建待办 · $title",
                    summaryDetail = remindMillis?.let { "精确提醒：${Formatters.formatDateTime(it)}" } ?: "无定时提醒"
                )
            }
            "finance" -> {
                val type = TransactionType.fromName(json.optString("type"))
                val amountCents = (json.optDouble("amount_yuan", 0.0) * 100.0).roundToLong()
                require(amountCents > 0L) { "Invalid amount from LLM" }
                val category = json.optString("category").ifBlank { "日常" }
                val accountHint = json.optString("account_hint").takeIf { it.isNotBlank() && it != "null" }
                val note = json.optString("note").ifBlank { rawTranscript }
                ParsedVoiceIntent.CreateTransaction(
                    type = type,
                    amountCents = amountCents,
                    category = category,
                    accountHint = accountHint,
                    note = note,
                    summaryTitle = "${type.label} ${Formatters.formatCurrency(amountCents)} · $category",
                    summaryDetail = "备注：$note"
                )
            }
            "vault" -> {
                val service = json.optString("service").ifBlank { "个人账号" }
                val user = json.optString("username").ifBlank { "默认账号" }
                val pass = json.optString("password")
                require(pass.isNotBlank()) { "Empty password" }
                val cat = VaultCategory.fromName(json.optString("category"))
                ParsedVoiceIntent.CreateVaultEntry(
                    serviceName = service,
                    username = user,
                    passwordPlain = pass,
                    category = cat,
                    summaryTitle = "加密存入密码本 · $service",
                    summaryDetail = "账号：$user · Android Keystore AES-256 加密"
                )
            }
            "sleep" -> {
                val bedMs = LocalDateTime.parse(json.getString("bed_iso")).atZone(zoneId).toInstant().toEpochMilli()
                val wakeMs = LocalDateTime.parse(json.getString("wake_iso")).atZone(zoneId).toInstant().toEpochMilli()
                val quality = json.optInt("quality", 4).coerceIn(1, 5)
                val note = json.optString("note").ifBlank { rawTranscript }
                val durMin = ((wakeMs - bedMs) / 60_000L).toInt().coerceAtLeast(1)
                ParsedVoiceIntent.CreateSleepRecord(
                    bedTimeMillis = bedMs,
                    wakeTimeMillis = wakeMs,
                    qualityScore = quality,
                    note = note,
                    summaryTitle = "记录睡眠 · ${Formatters.formatDurationMinutes(durMin)}",
                    summaryDetail = "${Formatters.formatTimeOnly(bedMs)} → ${Formatters.formatTimeOnly(wakeMs)}"
                )
            }
            else -> LocalIntentParser.parse(rawTranscript)
        }
    }
}

class VoiceActionRouter(
    private val remoteProvider: RemoteIntentProvider = OpenAiCompatibleIntentProvider()
) {
    /**
     * Local-first hybrid routing:
     * - By default (forceCloudAi = false), runs zero-latency offline Chinese speech normalization
     *   + rule parsing first. 90%+ daily commands (reminders, expenses, passwords, sleep) resolve
     *   instantly offline with zero API calls or cost.
     * - Falls back to cloud AI (DeepSeek / OpenAI-compatible) automatically if the local parser
     *   cannot classify a complex/ambiguous sentence, OR when the user explicitly requests AI calibration.
     */
    suspend fun routeText(
        transcript: String,
        config: VoiceApiConfig,
        forceCloudAi: Boolean = false
    ): VoiceRouteResult {
        val normalized = ChineseSpeechNormalizer.normalize(transcript)
        if (!forceCloudAi) {
            val local = LocalIntentParser.parse(normalized)
            if (local !is ParsedVoiceIntent.Unrecognized) {
                return VoiceRouteResult(
                    intent = local,
                    sourceLabel = "本地离线极速引擎（无需 AI）",
                    rawTranscript = transcript
                )
            }
        }

        if (config.enabled && config.apiKey.isNotBlank()) {
            val remote = remoteProvider.parseIntent(normalized, config)
            if (remote.isSuccess) {
                return VoiceRouteResult(
                    intent = remote.getOrThrow(),
                    sourceLabel = if (forceCloudAi) "云端 AI 精修 (${config.llmModel})" else "云端 AI 兜底校准 (${config.llmModel})",
                    rawTranscript = transcript
                )
            }
        }

        val fallback = LocalIntentParser.parse(normalized)
        return VoiceRouteResult(
            intent = fallback,
            sourceLabel = "本地离线引擎",
            rawTranscript = transcript
        )
    }
}
