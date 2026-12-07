package com.lifebutler.android.voice

import com.lifebutler.android.data.model.RepeatRule
import com.lifebutler.android.data.model.TodoPriority
import com.lifebutler.android.data.model.TransactionType
import com.lifebutler.android.data.model.VaultCategory
import com.lifebutler.android.data.model.VoiceApiConfig

sealed interface ParsedVoiceIntent {
    val summaryTitle: String
    val summaryDetail: String

    data class CreateTodo(
        val title: String,
        val notes: String = "",
        val remindAtMillis: Long?,
        val repeatRule: RepeatRule = RepeatRule.NONE,
        val priority: TodoPriority = TodoPriority.NORMAL,
        val category: String = "日程",
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CreateTransaction(
        val type: TransactionType,
        val amountCents: Long,
        val category: String,
        val accountHint: String?,
        val note: String,
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CreateVaultEntry(
        val serviceName: String,
        val username: String,
        val passwordPlain: String,
        val category: VaultCategory = VaultCategory.COMMON,
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class CreateSleepRecord(
        val bedTimeMillis: Long,
        val wakeTimeMillis: Long,
        val qualityScore: Int,
        val note: String,
        override val summaryTitle: String,
        override val summaryDetail: String
    ) : ParsedVoiceIntent

    data class Unrecognized(
        val rawText: String,
        val suggestion: String,
        override val summaryTitle: String = "暂未识别到具体指令",
        override val summaryDetail: String = suggestion
    ) : ParsedVoiceIntent
}

data class VoiceRouteResult(
    val intent: ParsedVoiceIntent,
    val sourceLabel: String,
    val rawTranscript: String
)

/**
 * Extension point for future cloud ASR providers (Whisper / Doubao / Aliyun / Azure).
 */
interface SpeechToTextProvider {
    val providerId: String
    suspend fun transcribe(audioBytes: ByteArray, mimeType: String, config: VoiceApiConfig): Result<String>
}

/**
 * Extension point for LLM Tool Calling intent extraction.
 */
interface RemoteIntentProvider {
    suspend fun parseIntent(transcript: String, config: VoiceApiConfig): Result<ParsedVoiceIntent>
}
