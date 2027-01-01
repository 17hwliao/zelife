package com.zelife.android.security

import com.zelife.android.data.db.protectedApiKey
import com.zelife.android.data.model.CustomTracker
import com.zelife.android.data.model.VoiceApiConfig
import com.zelife.android.voice.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReviewBoundaryTest {
    @Test fun unavailableKeystorePreservesStoredValueOnUnrelatedSaves() {
        assertEquals("stored", protectedApiKey("stored", "", { error("locked") }, { error("unexpected") }))
        assertEquals("stored", protectedApiKey("stored", "unchanged", { "unchanged" }, { error("unexpected") }))
        assertEquals("", protectedApiKey("stored", "", { "previous" }, { error("unexpected") }))
    }

    @Test fun encryptionFailureDoesNotProduceAnEmptyReplacement() {
        assertThrows(IllegalStateException::class.java) {
            protectedApiKey("stored", "changed", { "previous" }, { error("locked") })
        }
        assertThrows(IllegalStateException::class.java) {
            protectedApiKey("", "changed", { "" }, { "" })
        }
    }

    @Test fun lockedVaultRejectsReadEditAndDeleteAtTheRepositoryGate() {
        for (op in RecordOperation.entries) {
            val request = ParsedVoiceIntent.ManageRecord(op, VoiceNavTarget.VAULT, "service")
            assertNotNull(VoiceRecordCrudEngine.accessError(request, false))
            assertNull(VoiceRecordCrudEngine.accessError(request, true))
            assertNull(VoiceRecordCrudEngine.accessError(request.copy(module = VoiceNavTarget.SLEEP), false))
        }
    }

    @Test fun privateTrackerMetadataDoesNotEnterCloudContext() {
        val ctx = VoiceRoutingContext(customTrackers = listOf(
            CustomTracker(name = "私人记录", description = "不应发送", voiceKeywords = "私密别名", allowAgentAnalysis = false),
            CustomTracker(name = "公开记录")
        ))
        val prompt = OpenAiCompatibleIntentProvider().buildSystemPrompt(ctx)
        assertTrue("公开记录" in prompt)
        assertFalse(listOf("私人记录", "不应发送", "私密别名").any { it in prompt })
    }

    @Test fun privateTrackerAliasAndVaultStayLocalOnForcedAi() = runBlocking {
        var calls = 0
        val router = VoiceActionRouter(OpenAiCompatibleIntentProvider { _, _, _ -> calls++; "[]" })
        val config = VoiceApiConfig(enabled = true, apiKey = "test")
        val ctx = VoiceRoutingContext(customTrackers = listOf(
            CustomTracker(name = "个人表", voiceKeywords = "私人别名", allowAgentAnalysis = false)
        ))
        router.routeText("查询私人别名记录", config, ctx, forceCloudAi = true)
        router.routeText("更新当前记录备注为内容", config, ctx.copy(activeTab = VoiceNavTarget.VAULT), forceCloudAi = true)
        assertEquals(0, calls)
    }
}
