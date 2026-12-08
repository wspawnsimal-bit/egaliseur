package com.example.egaliseur

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.sqrt

/**
 * Résultat d'une analyse.
 * levelsDb    : énergie par octave de chaque bande (basses, médiums, aigus), en dB relatifs
 * suggestedDb : correction proposée pour chaque bande (en dB, + = monter, - = baisser)
 * spectrumDb  : spectre complet (pour l'affichage)
 */
data class Analysis(
    val levelsDb: FloatArray,
    val suggestedDb: FloatArray,
    val spectrumDb: FloatArray,
    val sampleRate: Int,
    val inputDb: Float,
    val active: Boolean
)

/**
 * Écoute le micro, calcule le spectre (FFT + fenêtre de Hann) et compare
 * l'énergie des 3 bandes à une cible « équilibrée » (bruit rose : même énergie
 * par octave). L'écart donne le réglage conseillé, lissé dans le temps.
 */
class AudioAnalyzer(private val onResult: (Analysis) -> Unit) {

    companion object {
        const val SAMPLE_RATE = 44100
        const val FFT_SIZE = 4096
        const val MAX_GAIN = 12f          // limite du réglage proposé (± dB)
        const val CORRECTION = 0.8f       // on corrige 80 % de l'écart (plus naturel)
        const val SMOOTHING = 0.08f       // lissage (plus petit = plus stable)
        const val SILENCE_DB = -60f       // en dessous : on considère qu'il n'y a pas de son

        // Limites des bandes (Hz)
        val BANDS = arrayOf(20f to 250f, 250f to 4000f, 4000f to 16000f)
    }

    @Volatile private var running = false
    private var thread: Thread? = null

    private val fft = FFT(FFT_SIZE)
    private val window = FloatArray(FFT_SIZE) {
        (0.5 - 0.5 * cos(2.0 * PI * it / (FFT_SIZE - 1))).toFloat()
    }
    private val smoothLevels = FloatArray(3) { Float.NaN }
    private val smoothGains = FloatArray(3)

    @SuppressLint("MissingPermission") // la permission est vérifiée dans MainActivity
    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "AudioAnalyzer").apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    fun reset() {
        smoothLevels.fill(Float.NaN)
        smoothGains.fill(0f)
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        // UNPROCESSED évite les filtres du téléphone (anti-bruit, AGC) qui faussent l'analyse
        val source = if (android.os.Build.VERSION.SDK_INT >= 24)
            MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.MIC

        var recorder = AudioRecord(
            source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, FFT_SIZE * 2)
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, FFT_SIZE * 2)
            )
        }

        val pcm = ShortArray(FFT_SIZE)
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val half = FFT_SIZE / 2
        val power = FloatArray(half)
        val binHz = SAMPLE_RATE.toFloat() / FFT_SIZE

        recorder.startRecording()
        try {
            while (running) {
                var read = 0
                while (read < FFT_SIZE && running) {
                    val r = recorder.read(pcm, read, FFT_SIZE - read)
                    if (r <= 0) break
                    read += r
                }
                if (read < FFT_SIZE) continue

                // Niveau d'entrée (RMS)
                var sum = 0.0
                for (i in 0 until FFT_SIZE) {
                    val s = pcm[i] / 32768f
                    sum += s * s
                    re[i] = s * window[i]
                    im[i] = 0f
                }
                val inputDb = (10 * log10(sum / FFT_SIZE + 1e-12)).toFloat()

                fft.transform(re, im)
                val spectrumDb = FloatArray(half)
                for (k in 0 until half) {
                    power[k] = re[k] * re[k] + im[k] * im[k]
                    spectrumDb[k] = (10 * log10(power[k] + 1e-12)).toFloat()
                }

                // Énergie par octave dans chaque bande
                val levels = FloatArray(3)
                for (b in 0 until 3) {
                    val (lo, hi) = BANDS[b]
                    val kLo = maxOf(1, (lo / binHz).toInt())
                    val kHi = minOf(half - 1, (hi / binHz).toInt())
                    var e = 0.0
                    for (k in kLo..kHi) e += power[k]
                    val octaves = log2(hi / lo)
                    levels[b] = (10 * log10(e / octaves + 1e-12)).toFloat()
                }

                val active = inputDb > SILENCE_DB
                if (active) {
                    for (b in 0 until 3) {
                        smoothLevels[b] = if (smoothLevels[b].isNaN()) levels[b]
                        else smoothLevels[b] + SMOOTHING * (levels[b] - smoothLevels[b])
                    }
                    // Cible : les trois bandes au même niveau (moyenne)
                    val mean = smoothLevels.average().toFloat()
                    for (b in 0 until 3) {
                        val deviation = smoothLevels[b] - mean
                        smoothGains[b] = (-deviation * CORRECTION).coerceIn(-MAX_GAIN, MAX_GAIN)
                    }
                }

                onResult(
                    Analysis(
                        levelsDb = smoothLevels.map { if (it.isNaN()) -100f else it }.toFloatArray(),
                        suggestedDb = smoothGains.copyOf(),
                        spectrumDb = spectrumDb,
                        sampleRate = SAMPLE_RATE,
                        inputDb = inputDb,
                        active = active
                    )
                )
            }
        } finally {
            recorder.stop()
            recorder.release()
        }
    }

    @Suppress("unused")
    private fun rms(x: FloatArray) = sqrt(x.fold(0f) { a, v -> a + v * v } / x.size)
}
