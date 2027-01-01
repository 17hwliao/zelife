package com.zelife.android.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceAutoDispatchPolicyTest {
    private val navigate = ParsedVoiceIntent.NavigateTo(VoiceNavTarget.TODO)
    private val mute = ParsedVoiceIntent.SetButtonSound(false)
    private val unknown = ParsedVoiceIntent.Unrecognized("嗯", "请补充")

    private fun decide(vararg actions: ParsedVoiceIntent) = VoiceAutoDispatchPolicy.evaluate(
        VoiceRouteResult(actions.toList(), "本地", "测试指令")
    )

    @Test fun singleSafeAction() {
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.AUTO_EXECUTE, listOf(navigate)), decide(navigate))
    }

    @Test fun compoundActionsKeepOrder() {
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.AUTO_EXECUTE, listOf(mute, navigate)),
            decide(mute, navigate))
    }

    @Test fun deleteTodoNeedsConfirmation() {
        val delete = ParsedVoiceIntent.DeleteTodo("开会")
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.REQUIRE_CONFIRMATION, listOf(delete)),
            decide(delete))
    }

    @Test fun rollbackBlocksEntireBatch() {
        val undo = ParsedVoiceIntent.DeleteLastTransaction()
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.REQUIRE_CONFIRMATION, listOf(mute, undo)),
            decide(mute, unknown, undo))
    }

    @Test fun genericDeleteIsDestructiveButSearchIsSafe() {
        val search = ParsedVoiceIntent.ManageRecord(RecordOperation.SEARCH, VoiceNavTarget.SLEEP, "昨天")
        assertEquals(VoiceAutoDispatchMode.REQUIRE_CONFIRMATION, decide(search.copy(operation = RecordOperation.DELETE)).mode)
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.AUTO_EXECUTE, listOf(search)), decide(unknown, search))
    }

    @Test fun unrecognizedOpensReview() {
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.OPEN_REVIEW, emptyList()), decide(unknown))
    }

    @Test fun emptyPlanOpensReview() {
        assertEquals(VoiceAutoDispatchDecision(VoiceAutoDispatchMode.OPEN_REVIEW, emptyList()), decide())
    }
}
