package com.wa.beastclient.data.media

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.wa.beastclient.data.db.WaUiDatabase
import dev.ffmpegkit.whisper.Whisper
import dev.ffmpegkit.whisper.WhisperConfig
import dev.ffmpegkit.whisper.WhisperModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Supported language entry for the Transcript language picker, matching official WhatsApp's
 * native-name + secondary-label layout.
 */
data class TranscriptLanguage(
    val code: String,
    val nativeName: String,
    val englishName: String
)

sealed interface TranscriptModelDownloadState {
    data object Idle : TranscriptModelDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : TranscriptModelDownloadState

    data class Error(val message: String) : TranscriptModelDownloadState
}

data class VoiceTranscriptState(
    val enabled: Boolean = false,
    val languageCode: String = "en",
    val isModelDownloaded: Boolean = false,
    val modelSizeBytes: Long = 0L,
    val downloadState: TranscriptModelDownloadState = TranscriptModelDownloadState.Idle,
    val activeMessageIds: Set<String> = emptySet(),
    val failedMessageIds: Map<String, String> = emptyMap()
) {
    val isReady: Boolean get() = enabled && isModelDownloaded
}

/**
 * On-device voice note transcription powered by whisper.cpp (`ggml-base.bin`, ~142 MB).
 *
 * Everything runs locally on the phone:
 * - No audio is ever sent to WhatsApp or any cloud server.
 * - One multilingual `base` model covers ~99 languages, so changing languages never requires
 *   re-downloading.
 * - Audio files (`.ogg` Opus, `.m4a`, `.mp3`, `.wav`) are decoded locally via Android's
 *   MediaExtractor/MediaCodec into a temporary 16 kHz mono WAV before running Whisper.
 */
object VoiceTranscriptionManager {
    private const val TAG = "VoiceTranscript"
    private const val PREFS_NAME = "wupp_voice_transcripts"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LANGUAGE = "language_code"

    const val MODEL_FILE_NAME = "ggml-base.bin"
    const val MODEL_DISPLAY_SIZE_MB = 142
    private const val MODEL_MIN_VALID_BYTES = 50L * 1024L * 1024L
    private const val MODEL_EXPECTED_BYTES = 147_951_465L
    private const val MODEL_URL =
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin"

    private const val TARGET_SAMPLE_RATE = 16_000
    private const val MAX_DECODE_DURATION_SEC = 300
    private const val MODEL_IDLE_UNLOAD_MS = 120_000L

    val SUPPORTED_LANGUAGES: List<TranscriptLanguage> = listOf(
        TranscriptLanguage("en", "English", "English"),
        TranscriptLanguage("es", "Español", "Spanish"),
        TranscriptLanguage("pt", "Português (Brasil)", "Portuguese (Brazil)"),
        TranscriptLanguage("ru", "Русский", "Russian"),
        TranscriptLanguage("ar", "العربية", "Arabic"),
        TranscriptLanguage("fr", "Français", "French"),
        TranscriptLanguage("it", "Italiano", "Italian"),
        TranscriptLanguage("tr", "Türkçe", "Turkish"),
        TranscriptLanguage("de", "Deutsch", "German"),
        TranscriptLanguage("hi", "हिन्दी", "Hindi"),
        TranscriptLanguage("ur", "اردو", "Urdu"),
        TranscriptLanguage("id", "Bahasa Indonesia", "Indonesian"),
        TranscriptLanguage("auto", "Auto-detect", "Auto-detect")
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inferenceMutex = Mutex()
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    private var downloadJob: Job? = null
    private var loadedModel: WhisperModel? = null
    private var idleUnloadJob: Job? = null

    private val _state = MutableStateFlow(VoiceTranscriptState())
    val state: StateFlow<VoiceTranscriptState> = _state.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val modelFile = modelFile(ctx)
        val modelReady = modelFile.exists() && modelFile.length() >= MODEL_MIN_VALID_BYTES
        val defaultLang = resolveDeviceLanguageCode(Locale.getDefault())
        val savedLang = sp.getString(KEY_LANGUAGE, defaultLang)?.takeIf { code ->
            SUPPORTED_LANGUAGES.any { it.code == code }
        } ?: defaultLang
        val savedEnabled = sp.getBoolean(KEY_ENABLED, false) && modelReady
        _state.update {
            it.copy(
                enabled = savedEnabled,
                languageCode = savedLang,
                isModelDownloaded = modelReady,
                modelSizeBytes = if (modelReady) modelFile.length() else 0L
            )
        }
    }

    fun resolveDeviceLanguageCode(locale: Locale = Locale.getDefault()): String {
        val lang = locale.language.lowercase(Locale.ROOT)
        return SUPPORTED_LANGUAGES.firstOrNull { it.code == lang && it.code != "auto" }?.code ?: "en"
    }

    /**
     * Orders languages with the device's own language first (matching official WhatsApp's
     * "Transcript language" picker), followed by the remaining languages.
     */
    fun orderedLanguages(locale: Locale = Locale.getDefault()): List<TranscriptLanguage> {
        val deviceCode = resolveDeviceLanguageCode(locale)
        val deviceEntry = SUPPORTED_LANGUAGES.firstOrNull { it.code == deviceCode }
        val others = SUPPORTED_LANGUAGES.filterNot { it.code == deviceCode }
        return if (deviceEntry != null) listOf(deviceEntry) + others else SUPPORTED_LANGUAGES
    }

    fun languageForCode(code: String): TranscriptLanguage =
        SUPPORTED_LANGUAGES.firstOrNull { it.code == code } ?: SUPPORTED_LANGUAGES.first()

    fun setEnabled(context: Context, enabled: Boolean) {
        ensureInit(context)
        val effective = enabled && _state.value.isModelDownloaded
        prefs?.edit()?.putBoolean(KEY_ENABLED, effective)?.apply()
        _state.update { it.copy(enabled = effective) }
    }

    fun setLanguage(context: Context, languageCode: String) {
        ensureInit(context)
        val valid = SUPPORTED_LANGUAGES.firstOrNull { it.code == languageCode }?.code ?: "en"
        prefs?.edit()?.putString(KEY_LANGUAGE, valid)?.apply()
        _state.update { it.copy(languageCode = valid) }
    }

    /**
     * Downloads the Whisper `base` model (~142 MB), enables voice transcripts upon completion,
     * and invokes [onComplete] on the main/caller dispatcher once ready.
     */
    fun startModelDownload(
        context: Context,
        selectedLanguageCode: String? = null,
        onComplete: (() -> Unit)? = null
    ) {
        ensureInit(context)
        val ctx = context.applicationContext
        if (selectedLanguageCode != null) {
            setLanguage(ctx, selectedLanguageCode)
        }
        if (_state.value.isModelDownloaded) {
            setEnabled(ctx, true)
            onComplete?.invoke()
            return
        }
        if (downloadJob?.isActive == true) return

        downloadJob = scope.launch {
            val target = modelFile(ctx)
            target.parentFile?.mkdirs()
            val partFile = File(target.parentFile, "$MODEL_FILE_NAME.part")
            _state.update {
                it.copy(
                    downloadState = TranscriptModelDownloadState.Downloading(
                        progress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = MODEL_EXPECTED_BYTES
                    )
                )
            }
            try {
                val request = Request.Builder().url(MODEL_URL).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body
                    val total = body.contentLength().takeIf { it > 0L } ?: MODEL_EXPECTED_BYTES
                    var downloaded = 0L
                    var lastEmitMs = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 120L || downloaded >= total) {
                                    lastEmitMs = now
                                    val progress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    _state.update {
                                        it.copy(
                                            downloadState = TranscriptModelDownloadState.Downloading(
                                                progress = progress,
                                                downloadedBytes = downloaded,
                                                totalBytes = total
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!isActive) {
                        partFile.delete()
                        _state.update { it.copy(downloadState = TranscriptModelDownloadState.Idle) }
                        return@launch
                    }
                }
                if (partFile.length() < MODEL_MIN_VALID_BYTES) {
                    partFile.delete()
                    throw IllegalStateException("Incomplete model download")
                }
                if (target.exists()) target.delete()
                if (!partFile.renameTo(target)) {
                    partFile.copyTo(target, overwrite = true)
                    partFile.delete()
                }
                prefs?.edit()?.putBoolean(KEY_ENABLED, true)?.apply()
                _state.update {
                    it.copy(
                        enabled = true,
                        isModelDownloaded = true,
                        modelSizeBytes = target.length(),
                        downloadState = TranscriptModelDownloadState.Idle
                    )
                }
                if (onComplete != null) {
                    withContext(Dispatchers.Main) { onComplete() }
                }
            } catch (e: CancellationException) {
                partFile.delete()
                _state.update { it.copy(downloadState = TranscriptModelDownloadState.Idle) }
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Model download failed", e)
                partFile.delete()
                _state.update {
                    it.copy(
                        downloadState = TranscriptModelDownloadState.Error(
                            e.message?.takeIf { m -> m.isNotBlank() } ?: "Download failed"
                        )
                    )
                }
            }
        }
    }

    fun cancelModelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update { it.copy(downloadState = TranscriptModelDownloadState.Idle) }
    }

    fun deleteModel(context: Context) {
        ensureInit(context)
        cancelModelDownload()
        scope.launch {
            inferenceMutex.withLock {
                releaseLoadedModelLocked()
            }
            val file = modelFile(context.applicationContext)
            runCatching { file.delete() }
            runCatching { File(file.parentFile, "$MODEL_FILE_NAME.part").delete() }
            prefs?.edit()?.putBoolean(KEY_ENABLED, false)?.apply()
            _state.update {
                it.copy(
                    enabled = false,
                    isModelDownloaded = false,
                    modelSizeBytes = 0L,
                    downloadState = TranscriptModelDownloadState.Idle
                )
            }
        }
    }

    /**
     * Transcribes a voice note file on-device and persists the result into Room's
     * `audio_transcript` column.
     */
    fun transcribeMessage(
        context: Context,
        messageId: String,
        localMediaPath: String,
        languageOverride: String? = null
    ) {
        ensureInit(context)
        val ctx = context.applicationContext
        if (!_state.value.isModelDownloaded) return
        if (messageId in _state.value.activeMessageIds) return

        _state.update {
            it.copy(
                activeMessageIds = it.activeMessageIds + messageId,
                failedMessageIds = it.failedMessageIds - messageId
            )
        }

        scope.launch {
            var tempWav: File? = null
            try {
                val source = File(localMediaPath)
                if (!source.exists() || source.length() <= 64L) {
                    throw IllegalStateException("Audio file unavailable")
                }

                val wavFile = decodeAudioToWav16kMono(ctx, source)
                    ?: throw IllegalStateException("Could not decode audio")
                tempWav = wavFile

                val lang = (languageOverride ?: _state.value.languageCode).ifBlank { "auto" }
                val rawText = inferenceMutex.withLock {
                    idleUnloadJob?.cancel()
                    val model = loadedModel ?: Whisper.loadModel(ctx, modelFile(ctx).absolutePath).also {
                        loadedModel = it
                    }
                    val result = Whisper.transcribe(
                        model = model,
                        audioPath = wavFile.absolutePath,
                        config = WhisperConfig(language = lang)
                    )
                    scheduleIdleUnload()
                    result.text
                }

                val cleaned = cleanWhisperTranscript(rawText)
                if (cleaned.isBlank()) {
                    _state.update {
                        it.copy(
                            activeMessageIds = it.activeMessageIds - messageId,
                            failedMessageIds = it.failedMessageIds + (messageId to "no_speech")
                        )
                    }
                } else {
                    WaUiDatabase.getInstance(ctx).waDao().updateAudioTranscript(messageId, cleaned)
                    _state.update {
                        it.copy(
                            activeMessageIds = it.activeMessageIds - messageId,
                            failedMessageIds = it.failedMessageIds - messageId
                        )
                    }
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(activeMessageIds = it.activeMessageIds - messageId) }
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Transcription failed for $messageId", e)
                _state.update {
                    it.copy(
                        activeMessageIds = it.activeMessageIds - messageId,
                        failedMessageIds = it.failedMessageIds + (messageId to (e.message ?: "error"))
                    )
                }
            } finally {
                tempWav?.let { runCatching { it.delete() } }
            }
        }
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(MODEL_IDLE_UNLOAD_MS)
            inferenceMutex.withLock {
                releaseLoadedModelLocked()
            }
        }
    }

    private fun releaseLoadedModelLocked() {
        val m = loadedModel ?: return
        loadedModel = null
        runCatching { Whisper.releaseModel(m) }
    }

    private fun ensureInit(context: Context) {
        if (prefs == null) init(context)
    }

    fun modelFile(context: Context): File =
        File(File(context.filesDir, "whisper_models"), MODEL_FILE_NAME)

    /**
     * Strips Whisper non-speech tokens like `[BLANK_AUDIO]` or `(silence)` and normalizes spacing.
     */
    internal fun cleanWhisperTranscript(raw: String): String {
        val stripped = raw
            .replace(Regex("\\[\\s*(BLANK_AUDIO|Silence|SILENCE|INAUDIBLE|Music|MUSIC|NOISE|Noise)\\s*]"), " ")
            .replace(Regex("\\(\\s*(silence|inaudible|music|blank audio)\\s*\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return stripped
    }

    /**
     * Decodes any Android-supported audio file (`.ogg` Opus, `.m4a`, `.mp3`, `.wav`) into a
     * temporary 16 kHz mono 16-bit PCM WAV file for Whisper.
     */
    private fun decodeAudioToWav16kMono(context: Context, source: File): File? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(source.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 48_000
            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val maxSamples = MAX_DECODE_DURATION_SEC * sampleRate
            val pcmOut = ByteArrayOutputStream(64 * 1024)
            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var totalMonoSamples = 0

            while (!sawOutputEos && totalMonoSamples < maxSamples) {
                if (!sawInputEos) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                decoder.queueInputBuffer(inIdx, 0, size, pts, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }

                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            val monoShorts = toMonoPcm16(chunk, channelCount, pcmEncoding)
                            val byteBuf = ByteBuffer.allocate(monoShorts.size * 2)
                                .order(ByteOrder.LITTLE_ENDIAN)
                            for (s in monoShorts) byteBuf.putShort(s)
                            pcmOut.write(byteBuf.array())
                            totalMonoSamples += monoShorts.size
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.size < 32) return null
            val monoCount = rawBytes.size / 2
            val monoPcm = ShortArray(monoCount)
            ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(monoPcm)

            val resampled = resampleLinear(monoPcm, sampleRate, TARGET_SAMPLE_RATE)
            val tempDir = File(context.cacheDir, "whisper_tmp").apply { mkdirs() }
            val wavFile = File(tempDir, "ptt_${System.nanoTime()}.wav")
            writeWav16Mono(wavFile, resampled, TARGET_SAMPLE_RATE)
            wavFile
        } catch (e: Throwable) {
            Log.w(TAG, "Audio decode failed for ${source.name}", e)
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    internal fun toMonoPcm16(bytes: ByteArray, channels: Int, encoding: Int): ShortArray {
        val ch = channels.coerceAtLeast(1)
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val floats = bytes.size / 4
            val frames = floats / ch
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            return ShortArray(frames) { f ->
                var acc = 0f
                for (c in 0 until ch) acc += buf.get(f * ch + c)
                ((acc / ch).coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        val shorts = bytes.size / 2
        val frames = shorts / ch
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        if (ch == 1) {
            return ShortArray(frames) { buf.get(it) }
        }
        return ShortArray(frames) { f ->
            var acc = 0
            for (c in 0 until ch) acc += buf.get(f * ch + c).toInt()
            (acc / ch).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    internal fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (input.isEmpty() || fromRate <= 0 || fromRate == toRate) return input
        val outLen = ((input.size.toLong() * toRate) / fromRate).toInt().coerceAtLeast(1)
        val ratio = fromRate.toDouble() / toRate.toDouble()
        return ShortArray(outLen) { i ->
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, input.lastIndex)
            val next = (idx + 1).coerceAtMost(input.lastIndex)
            val frac = pos - idx
            val sample = input[idx] * (1.0 - frac) + input[next] * frac
            sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun writeWav16Mono(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataLen = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataLen)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            val body = ByteBuffer.allocate(dataLen).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm) body.putShort(s)
            out.write(body.array())
        }
    }
}
