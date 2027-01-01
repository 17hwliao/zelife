package com.zelife.android.ui.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.staticCompositionLocalOf
import com.zelife.android.R

/**
 * Low-latency SoundPool player for the blog CARD_HOVER tactile button tick
 * (`res/raw/zine_button_tick.wav`, 48kHz mono 16-bit PCM).
 * Enforces 90ms debounce throttling and respects mute/volume/lifecycle state.
 */
class ZineSoundEngine(context: Context) {
    private val appContext = context.applicationContext
    private var soundPool: SoundPool? = null
    private var tickSoundId: Int = 0
    @Volatile
    private var loaded: Boolean = false
    @Volatile
    private var released: Boolean = false
    @Volatile
    private var lastPlayedAtMs: Long = 0L

    @Volatile
    var enabled: Boolean = true
    @Volatile
    var volume: Float = 0.85f

    init {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0 && sampleId == tickSoundId) {
                    loaded = true
                }
            }
            tickSoundId = pool.load(appContext, R.raw.zine_button_tick, 1)
            soundPool = pool
        }
    }

    fun updatePreferences(enabled: Boolean, volume: Float) {
        this.enabled = enabled
        this.volume = volume.coerceIn(0f, 1f)
    }

    fun playTick(forceEnabled: Boolean = true) {
        if (!forceEnabled || !enabled || released || !loaded) return
        val vol = volume.coerceIn(0f, 1f)
        if (vol <= 0.001f) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPlayedAtMs < THROTTLE_MS) return
        lastPlayedAtMs = now
        val pool = soundPool ?: return
        runCatching {
            pool.play(tickSoundId, vol, vol, 1, 0, 1.0f)
        }
    }

    fun release() {
        released = true
        loaded = false
        runCatching { soundPool?.release() }
        soundPool = null
    }

    companion object {
        private const val THROTTLE_MS = 90L
    }
}

val LocalZineSound = staticCompositionLocalOf<ZineSoundEngine?> { null }
