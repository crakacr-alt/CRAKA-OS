package dev.omalauncher.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Supertonic reads plain text itself; sherpa-onnx 2 dropped eSpeak, which Piper and Kokoro voices need to read anything
 * but the words in their lexicons. Supertonic makes a text whole before any of it can play (about a third of its length
 * on a Pixel 9a). The model takes about 150 MB in memory.
 */
internal class SherpaVoice(
    private val context: Context,
    private val chunk: (Int) -> Unit,
    private val playback: (Int, Boolean) -> Unit,
    private val mouth: (Int, MouthShape) -> Unit,
    private val done: (Int, Boolean) -> Unit,
) {
    private class Job(
        val text: String,
        val language: String,
        val rate: Float,
        val voice: Int,
        val generation: Int,
        val last: Boolean,
        val trackMouth: Boolean = false,
        val ticket: NeuralVoiceTicket? = null,
    )

    private val queue = LinkedBlockingQueue<Job>()

    @Volatile private var generation = 0

    private var thread: Thread? = null

    private var loaded: OfflineTts? = null
    private var loadedRevision = -1L

    @Volatile private var track: AudioTrack? = null

    @Volatile private var playing = -1

    fun warmUp() {
        queue += Job("", "", 1f, 0, generation, last = false)
        ensure()
    }

    fun say(
        text: String,
        language: String,
        rate: Float,
        voice: Int,
        trackMouth: Boolean,
    ) {
        val now = generation
        val starts = queue.none { it.text.isNotEmpty() } && pieces.none { it.generation == now } && playing != now
        val parts = parts(text, starts)
        val ticket = NeuralVoiceTicket(now)
        if (parts.isEmpty()) {
            ticket.fail()
            if (ticket.complete() && isCurrent(now)) done(now, false)
            return
        }
        parts.forEachIndexed { i, part -> queue += Job(part, language, rate, voice, now, last = i == parts.lastIndex, trackMouth = trackMouth, ticket = ticket) }
        ensure()
    }

    fun isCurrent(id: Int) = id == generation
    fun currentGeneration() = generation

    fun stop() {
        generation++
        queue.clear()
        pieces.clear()
        mouthSegments.clear()
        track?.let {
            runCatching {
                it.positionNotificationPeriod = 0
                it.pause()
                it.flush()
            }
        }
    }

    @Synchronized
    private fun ensure() {
        if (thread != null) return
        thread = Thread(::run, "supertonic").apply { start() }
        Thread(::play, "supertonic-play").start()
    }

    private fun run() {
        while (true) {
            val job = queue.poll(IDLE_MIN, TimeUnit.MINUTES)
            if (job == null || !SupertonicModel.files.downloaded(context)) letGo()
            if (job == null) continue
            val ticket = job.ticket
            if (job.generation != generation || ticket?.isActive() == false) continue
            try {
                val rate = read(job)
                if (job.last && ticket != null && isCurrent(ticket.generation) && ticket.isActive()) {
                    pieces += Piece(null, rate, job.generation, ticket = ticket)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "reading failed", e)
                if (ticket != null && isCurrent(ticket.generation)) {
                    ticket.fail()
                    pieces += Piece(null, 0, job.generation, ticket = ticket)
                }
            }
        }
    }

    private fun letGo() {
        val tts = loaded ?: return
        loaded = null
        loadedRevision = -1L
        runCatching { tts.release() }
        Log.i(TAG, "model let go")
    }

    private fun load(): OfflineTts {
        val files = SupertonicModel.files
        check(!files.transferring()) { "Voice model transfer in progress" }
        loaded?.let {
            if (loadedRevision == files.contentRevision) return it
            letGo()
        }
        // A missing or half-deleted file can abort the process in the native code, not throw.
        check(files.downloaded(context)) { "Supertonic isn't downloaded" }
        val began = SystemClock.elapsedRealtime()
        val dir = SupertonicModel.dir(context)
        fun f(name: String) = File(dir, name).path
        val config =
            OfflineTtsModelConfig(
                supertonic =
                    OfflineTtsSupertonicModelConfig(
                        durationPredictor = f("duration_predictor.int8.onnx"),
                        textEncoder = f("text_encoder.int8.onnx"),
                        vectorEstimator = f("vector_estimator.int8.onnx"),
                        vocoder = f("vocoder.int8.onnx"),
                        ttsJson = f("tts.json"),
                        unicodeIndexer = f("unicode_indexer.bin"),
                        voiceStyle = f("voice.bin"),
                    ),
                numThreads = THREADS,
            )
        return files.withVerifiedFiles(context) {
            val tts = OfflineTts(null, OfflineTtsConfig(model = config))
            Log.i(TAG, "loaded in ${SystemClock.elapsedRealtime() - began} ms")
            loaded = tts
            loadedRevision = files.contentRevision
            tts
        }
    }

    private fun read(job: Job): Int {
        val tts = load()
        val rate = tts.sampleRate()
        check(rate > 0) { "Invalid speech sample rate" }
        if (job.text.isEmpty()) return rate
        val began = SystemClock.elapsedRealtime()
        val audio =
            tts.generateWithConfigAndCallback(
                job.text,
                // Normal speed, sped up as it plays: Supertonic's own speed above 1 makes a short sentence silent ("Got
                // it." at 1.5x is 0.9 s of nothing) and cuts longer ones short.
                GenerationConfig(sid = job.voice, speed = 1f, numSteps = STEPS, extra = mapOf("lang" to job.language)),
                // A class, not a lambda: sherpa's JNI calls invoke([F)Ljava/lang/Integer;, which a desugared lambda lacks.
                callback =
                    object : (FloatArray) -> Int {
                        // The whole text comes in one call; the audio is taken from the result. 0 stops it.
                        override fun invoke(samples: FloatArray): Int = if (job.generation == generation && job.ticket?.isActive() != false) 1 else 0
                    },
            )
        val samples = trim(audio.samples, rate, ends(job.text))
        val ticket = job.ticket
        if (job.generation == generation && ticket != null && ticket.isActive()) {
            check(samples.isNotEmpty() && samples.all(Float::isFinite)) { "No usable speech samples" }
            val shape = if (job.trackMouth) AudioMouth(job.text, job.language, samples, rate) else null
            pieces += Piece(samples, rate, job.generation, job.rate, shape, ticket)
        }
        Log.i(TAG, "${job.text.length} characters: ${samples.size * 1000L / rate} ms of speech in ${SystemClock.elapsedRealtime() - began} ms")
        return rate
    }

    private fun track(rate: Int): AudioTrack {
        track?.let { if (it.sampleRate == rate) return it else close() }
        // Room for Android to speed it up: with only the minimum, a speed above 1 is refused as out of range.
        val size = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT) * 4, rate)
        return AudioTrack
            .Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setBufferSizeInBytes(size)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { track = it }
    }

    private class Piece(
        val samples: FloatArray?,
        val rate: Int,
        val generation: Int,
        val speed: Float = 1f,
        val mouth: AudioMouth? = null,
        val ticket: NeuralVoiceTicket,
    )

    private val pieces = LinkedBlockingQueue<Piece>()

    private var written = 0L

    private class MouthSegment(val start: Long, val end: Long, val id: Int, val shapes: AudioMouth)

    private val mouthSegments = ConcurrentLinkedQueue<MouthSegment>()
    private val mouthListener = object : AudioTrack.OnPlaybackPositionUpdateListener {
        private var previous: Pair<Int, MouthShape>? = null

        override fun onMarkerReached(track: AudioTrack) = Unit

        override fun onPeriodicNotification(track: AudioTrack) {
            if (track !== this@SherpaVoice.track) return
            val frame = track.playbackHeadPosition.toLong() and 0xffffffffL
            val id = generation
            val segment = mouthSegments.firstOrNull { it.id == id && frame < it.end }
            while (true) {
                val earliest = mouthSegments.peek() ?: break
                if (earliest.id == id && frame < earliest.end) break
                mouthSegments.remove(earliest)
            }
            val shape = segment?.shapes?.at(frame - segment.start) ?: MouthShape.Rest
            val current = id to shape
            if (previous != current && isCurrent(id)) {
                previous = current
                mouth(id, shape)
            }
        }
    }

    /**
     * A reply gets a stream of its own, the way Android's engine does it, and starts with a little silence while the
     * speaker wakes.
     */
    private fun finish(ticket: NeuralVoiceTicket, success: Boolean) {
        if (!success) ticket.fail()
        if (ticket.complete() && isCurrent(ticket.generation)) {
            playback(ticket.generation, false)
            done(ticket.generation, !ticket.failed())
        }
    }

    private fun active(piece: Piece) = isCurrent(piece.generation) && piece.ticket.isActive()

    private fun play() {
        while (true) {
            val piece = pieces.take()
            if (!isCurrent(piece.generation) || piece.ticket.completed()) continue
            if (piece.samples == null) {
                try {
                    if (piece.ticket.isActive()) {
                        val out = track ?: error("No speech playback")
                        drain(out, piece)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "playing failed", e)
                    piece.ticket.fail()
                } finally {
                    close()
                    finish(piece.ticket, !piece.ticket.failed())
                }
                continue
            }
            if (!active(piece)) continue
            try {
                write(piece.samples, piece)
            } catch (e: Exception) {
                if (isCurrent(piece.generation)) {
                    Log.w(TAG, "playing failed", e)
                    close()
                    finish(piece.ticket, false)
                }
            }
        }
    }

    private fun write(
        samples: FloatArray,
        piece: Piece,
    ) {
        if (playing != piece.generation && track != null) close()
        val out = track(piece.rate)
        check(out.state == AudioTrack.STATE_INITIALIZED) { "Audio output unavailable" }
        playing = piece.generation
        val starting = out.playState != AudioTrack.PLAYSTATE_PLAYING
        if (starting) {
            out.play()
            written = 0
            runCatching { out.playbackParams = PlaybackParams().setSpeed(piece.speed).setPitch(1f) }.onFailure { Log.w(TAG, "can't play at ${piece.speed}x", it) }
            val lead = FloatArray(piece.rate * LEAD_MS / 1000)
            written += writeFrames(out, lead, piece, false)
        }
        piece.mouth?.let { shapes ->
            mouthSegments.add(MouthSegment(written, written + samples.size, piece.generation, shapes))
            if (out.positionNotificationPeriod == 0) {
                out.setPlaybackPositionUpdateListener(mouthListener, Handler(Looper.getMainLooper()))
                out.positionNotificationPeriod = piece.rate / 50
            }
        }
        written += writeFrames(out, samples, piece, true)
    }

    private fun writeFrames(out: AudioTrack, samples: FloatArray, piece: Piece, voiced: Boolean): Int {
        var at = 0
        var until = SystemClock.elapsedRealtime() + STALL_MS
        while (at < samples.size && active(piece)) {
            val n = out.write(samples, at, minOf(piece.rate / 4, samples.size - at).coerceAtLeast(1), AudioTrack.WRITE_NON_BLOCKING)
            check(n >= 0) { "Audio write failed: $n" }
            if (n == 0) {
                check(SystemClock.elapsedRealtime() < until) { "Audio write stalled" }
                SystemClock.sleep(10)
                continue
            }
            if (voiced && at == 0 && active(piece)) {
                val lead = piece.rate * LEAD_MS / 1000
                val leadUntil = SystemClock.elapsedRealtime() + LEAD_MS * 2
                while (active(piece) && SystemClock.elapsedRealtime() < leadUntil &&
                    (out.playbackHeadPosition.toLong() and 0xffffffffL) < lead) SystemClock.sleep(10)
                if (active(piece)) playback(piece.generation, true)
            }
            at += n
            until = SystemClock.elapsedRealtime() + STALL_MS
            if (voiced && active(piece)) chunk(piece.generation)
        }
        return at
    }

    private fun drain(out: AudioTrack, piece: Piece) {
        var previous = out.playbackHeadPosition.toLong() and 0xffffffffL
        var until = SystemClock.elapsedRealtime() + STALL_MS
        while (active(piece) && previous < written) {
            check(SystemClock.elapsedRealtime() < until) { "Audio drain stalled" }
            SystemClock.sleep(20)
            val at = out.playbackHeadPosition.toLong() and 0xffffffffL
            if (at > previous) until = SystemClock.elapsedRealtime() + STALL_MS
            previous = at
        }
        if (isCurrent(piece.generation)) check(piece.ticket.failed() || previous >= written) { "Audio not fully played" }
    }

    private fun close() {
        val out = track ?: return
        track = null
        mouthSegments.clear()
        playing = -1
        runCatching { out.stop() }
        runCatching { out.release() }
    }

    companion object {
        private const val TAG = "supertonic"
        private const val THREADS = 4

        /** Denoising steps: more sound better and take longer; 5 is Supertonic's own default. */
        private const val STEPS = 5

        /** Silence ahead of a reply, while the speaker wakes up. */
        private const val LEAD_MS = 300

        private const val IDLE_MIN = 5L
        private const val STALL_MS = 5000L

        const val MOST = 200

        const val FIRST = 80
        const val FIRST_MIN = 20

        private val SENTENCE_END = setOf('.', '!', '?', '…', '。', '！', '？')
        private val PAUSES = setOf(',', ';', ':', '–', '—', '，', '；', '：', '、')

        /** Supertonic reads a text without letters or digits ("...", emoji) as babble or silence. */
        fun parts(
            text: String,
            first: Boolean,
        ): List<String> {
            if (text.none(Char::isLetterOrDigit)) return emptyList()
            val parts = ArrayList<String>()
            var rest = text.trim()
            if (first && rest.length > FIRST) {
                val cut = (FIRST_MIN until minOf(rest.length - 1, MOST)).firstOrNull { rest[it] in PAUSES && rest[it + 1].isWhitespace() }
                if (cut != null) {
                    parts += rest.substring(0, cut + 1)
                    rest = rest.substring(cut + 1).trim()
                }
            }
            while (rest.length > MOST) {
                val window = rest.substring(0, MOST)
                val cut =
                    window.indexOfLast { it in PAUSES || it in SENTENCE_END }.takeIf { it >= MOST / 2 }?.plus(1)
                        ?: window.lastIndexOf(' ').takeIf { it >= MOST / 2 }
                        ?: MOST
                parts += rest.substring(0, cut).trim()
                rest = rest.substring(cut).trim()
            }
            if (rest.isNotEmpty()) parts += rest
            return parts.filter { it.any(Char::isLetterOrDigit) }
        }

        fun ends(text: String) = text.trimEnd().lastOrNull()?.let { it in SENTENCE_END } ?: false

        private const val QUIET = 0.01f

        /** Supertonic puts silence around a text: about 0.35 s before, 0.5 s after. */
        fun trim(
            samples: FloatArray,
            rate: Int,
            sentence: Boolean,
        ): FloatArray {
            val start = samples.indexOfFirst { abs(it) > QUIET }
            if (start < 0) return FloatArray(0)
            val end = samples.indexOfLast { abs(it) > QUIET } + 1
            val from = maxOf(0, start - rate * BEFORE_MS / 1000)
            val to = minOf(samples.size, end + rate * (if (sentence) AFTER_SENTENCE_MS else AFTER_PAUSE_MS) / 1000)
            return samples.copyOfRange(from, to)
        }

        private const val BEFORE_MS = 40
        private const val AFTER_PAUSE_MS = 150
        private const val AFTER_SENTENCE_MS = 300
    }
}
