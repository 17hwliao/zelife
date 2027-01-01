package com.zelife.android.voice

enum class VoiceAutoDispatchMode {
    AUTO_EXECUTE,
    REQUIRE_CONFIRMATION,
    OPEN_REVIEW
}

data class VoiceAutoDispatchDecision(
    val mode: VoiceAutoDispatchMode,
    val executableActions: List<ParsedVoiceIntent>
)

object VoiceAutoDispatchPolicy {
    fun evaluate(result: VoiceRouteResult): VoiceAutoDispatchDecision {
        val recognized = result.actions.filterNot { it is ParsedVoiceIntent.Unrecognized }
        val mode = when {
            recognized.isEmpty() -> VoiceAutoDispatchMode.OPEN_REVIEW
            recognized.any { it.isDestructive } -> VoiceAutoDispatchMode.REQUIRE_CONFIRMATION
            else -> VoiceAutoDispatchMode.AUTO_EXECUTE
        }
        return VoiceAutoDispatchDecision(mode, recognized)
    }
}
