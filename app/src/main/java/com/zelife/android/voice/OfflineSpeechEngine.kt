package com.zelife.android.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

enum class OfflineAsrState {
    IDLE,
    LOADING_MODEL,
    RECORDING,
    TRANSCRIBING,
    ERROR
}

data class MicSessionState(
    val state: OfflineAsrState = OfflineAsrState.IDLE,
    val amplitude: Float = 0f,
    val elapsedMillis: Long = 0L,
    val modelReady: Boolean = false,
    val statusMessage: String = "端侧离线中文语音引擎就绪"
)

/**
 * Fully offline, on-device Mandarin speech recognition engine using Android AudioRecord (16kHz PCM)
 * + Sherpa-ONNX Paraformer int8. Works on any Android phone without Google Speech Services or cloud ASR.
 */
class OfflineSpeechEngine(private val appContext: Context) {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    private var recordJob: Job? = null
    private var closingJob: Job? = null
    private val sampleLock = Any()
    private val recordedChunks = mutableListOf<FloatArray>()
    private var totalSamples = 0

    private val _micState = MutableStateFlow(MicSessionState())
    val micState: StateFlow<MicSessionState> = _micState.asStateFlow()

    fun warmUpAsync() {
        engineScope.launch {
            runCatching { ensureRecognizerSilently() }
        }
    }

    private suspend fun ensureRecognizer(): OfflineRecognizer = initMutex.withLock {
        recognizer?.let { return it }
        _micState.value = _micState.value.copy(
            state = OfflineAsrState.LOADING_MODEL,
            statusMessage = "正在加载端侧离线语音模型..."
        )
        val created = withContext(Dispatchers.IO) {
            val config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(
                    sampleRate = SAMPLE_RATE,
                    featureDim = 80
                ),
                modelConfig = OfflineModelConfig(
                    paraformer = OfflineParaformerModelConfig(
                        model = MODEL_ASSET_PATH
                    ),
                    tokens = TOKENS_ASSET_PATH,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu"
                )
            )
            OfflineRecognizer(assetManager = appContext.assets, config = config)
        }
        recognizer = created
        _micState.value = _micState.value.copy(
            state = OfflineAsrState.IDLE,
            modelReady = true,
            statusMessage = "端侧离线中文识别已就绪（无需联网）"
        )
        created
    }

    @SuppressLint("MissingPermission")
    fun startRecording(onAutoStop: () -> Unit = {}) {
        if (recordJob?.isActive == true) return
        synchronized(sampleLock) {
            recordedChunks.clear()
            totalSamples = 0
        }

        val closing = closingJob
        closingJob = null
        recordJob = engineScope.launch {
            closing?.join()
            ensureActive()
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(SAMPLE_RATE / 2)

            val audioRecord = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull()

            if (audioRecord == null || audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                audioRecord?.release()
                ensureActive()
                _micState.value = _micState.value.copy(
                    state = OfflineAsrState.ERROR,
                    amplitude = 0f,
                    statusMessage = "麦克风初始化失败，请检查系统录音权限"
                )
                return@launch
            }

            val startMs = android.os.SystemClock.elapsedRealtime()
            synchronized(sampleLock) {
                if (!isActive) {
                    audioRecord.release()
                    return@launch
                }
                _micState.value = _micState.value.copy(
                    state = OfflineAsrState.RECORDING, amplitude = 0.08f, elapsedMillis = 0L,
                    statusMessage = "正在收音，请直接说出指令..."
                )
            }

            // Pre-load ONNX model in parallel while user is speaking
            launch { runCatching { ensureRecognizerSilently() } }

            val shortBuf = ShortArray(1600) // 100ms chunks at 16kHz
            try {
                audioRecord.startRecording()
                while (isActive) {
                    val read = audioRecord.read(shortBuf, 0, shortBuf.size)
                    ensureActive()
                    check(read > 0) { "录音中断" }
                    val floats = FloatArray(read)
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = shortBuf[i] / 32768.0f
                        floats[i] = v
                        sumSq += (v * v).toDouble()
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    val normalizedAmp = (rms * 5.5f).coerceIn(0.05f, 1.0f)
                    val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
                    synchronized(sampleLock) {
                        ensureActive()
                        recordedChunks.add(floats)
                        totalSamples += read
                        _micState.value = _micState.value.copy(
                            state = OfflineAsrState.RECORDING, amplitude = normalizedAmp, elapsedMillis = elapsed
                        )
                    }
                    if (elapsed >= MAX_RECORD_MS) {
                        withContext(Dispatchers.Main) { onAutoStop() }
                        break
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                synchronized(sampleLock) {
                    ensureActive()
                    recordedChunks.clear()
                    totalSamples = 0
                    _micState.value = _micState.value.copy(state = OfflineAsrState.ERROR, amplitude = 0f,
                        statusMessage = "录音中断，请检查麦克风权限或设备占用情况")
                }
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
            }
        }
    }

    private suspend fun ensureRecognizerSilently() {
        initMutex.withLock {
            if (recognizer != null) return
            val config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    paraformer = OfflineParaformerModelConfig(model = MODEL_ASSET_PATH),
                    tokens = TOKENS_ASSET_PATH,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu"
                )
            )
            recognizer = OfflineRecognizer(assetManager = appContext.assets, config = config)
            _micState.update { it.copy(modelReady = true) }
        }
    }

    suspend fun stopAndTranscribe(): Result<String> {
        val job = recordJob
        recordJob = null
        if (job != null) {
            job.cancel()
            job.join()
        }

        val samples = synchronized(sampleLock) {
            if (totalSamples == 0) {
                FloatArray(0)
            } else {
                val merged = FloatArray(totalSamples)
                var pos = 0
                for (chunk in recordedChunks) {
                    System.arraycopy(chunk, 0, merged, pos, chunk.size)
                    pos += chunk.size
                }
                recordedChunks.clear()
                totalSamples = 0
                merged
            }
        }

        if (samples.size < SAMPLE_RATE / 4) {
            _micState.value = _micState.value.copy(
                state = OfflineAsrState.IDLE,
                amplitude = 0f,
                elapsedMillis = 0L,
                statusMessage = "说话时间太短，请再试一次"
            )
            return Result.failure(IllegalArgumentException("录音时间过短，请多说几个字"))
        }

        _micState.value = _micState.value.copy(
            state = OfflineAsrState.TRANSCRIBING,
            amplitude = 0f,
            statusMessage = "端侧离线模型正在转写文字..."
        )

        return withContext(Dispatchers.Default) {
            runCatching {
                val engine = ensureRecognizer()
                val stream = engine.createStream()
                try {
                    stream.acceptWaveform(samples, SAMPLE_RATE)
                    engine.decode(stream)
                    val raw = engine.getResult(stream).text.trim()
                    raw
                } finally {
                    stream.release()
                }
            }.onSuccess { text ->
                _micState.value = _micState.value.copy(
                    state = OfflineAsrState.IDLE,
                    amplitude = 0f,
                    elapsedMillis = 0L,
                    modelReady = true,
                    statusMessage = if (text.isBlank()) "未听清语音内容，请靠近麦克风重试" else "端侧离线转写完成"
                )
            }.onFailure { err ->
                _micState.value = _micState.value.copy(
                    state = OfflineAsrState.ERROR,
                    amplitude = 0f,
                    elapsedMillis = 0L,
                    statusMessage = "离线识别异常：${err.message ?: "请重试"}"
                )
            }
        }
    }

    fun cancelRecording() {
        recordJob?.let {
            it.cancel()
            closingJob = it
        }
        recordJob = null
        synchronized(sampleLock) {
            recordedChunks.clear()
            totalSamples = 0
        }
        _micState.value = _micState.value.copy(
            state = OfflineAsrState.IDLE,
            amplitude = 0f,
            elapsedMillis = 0L,
            statusMessage = "端侧离线中文语音引擎就绪"
        )
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val MAX_RECORD_MS = 30_000L
        private const val MODEL_ASSET_PATH = "asr-model/model.int8.onnx"
        private const val TOKENS_ASSET_PATH = "asr-model/tokens.txt"
    }
}
