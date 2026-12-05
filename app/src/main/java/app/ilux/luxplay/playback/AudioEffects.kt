package app.ilux.luxplay.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import app.ilux.luxplay.data.SoundMode
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ln

/** Bộ chỉnh âm theo chế độ. "Tự động" chọn theo thể loại và giờ trong ngày (dựa trên luật). */
class AudioEffects {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var loud: LoudnessEnhancer? = null

    // Gain (dB) tại 60, 230, 910, 3600, 14000 Hz; bass 0..1000; loudness (millibel).
    private class Preset(val db: FloatArray, val bass: Int = 0, val loud: Int = 0)

    private val anchors = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

    private fun preset(m: SoundMode) = when (m) {
        SoundMode.FLAT, SoundMode.AUTO -> Preset(floatArrayOf(0f, 0f, 0f, 0f, 0f))
        SoundMode.VOCAL -> Preset(floatArrayOf(-2f, 0f, 3f, 3f, 1f))
        SoundMode.POP -> Preset(floatArrayOf(2f, 1f, 0f, 2f, 3f), 200)
        SoundMode.ROCK -> Preset(floatArrayOf(4f, 2f, -1f, 2f, 4f), 300)
        SoundMode.EDM -> Preset(floatArrayOf(5f, 3f, -1f, 1f, 3f), 600)
        SoundMode.CLASSIC -> Preset(floatArrayOf(2f, 0f, 0f, 1f, 2f))
        SoundMode.NIGHT -> Preset(floatArrayOf(-4f, -1f, 1f, 0f, -2f))
        SoundMode.HIGHWAY -> Preset(floatArrayOf(1f, 0f, 2f, 3f, 2f), 200, 500)
    }

    fun resolve(mode: SoundMode, genre: String, title: String): SoundMode {
        if (mode != SoundMode.AUTO) return mode
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 22 || hour < 5) return SoundMode.NIGHT
        val text = "$genre $title".lowercase()
        fun has(vararg k: String) = k.any { it in text }
        return when {
            has("bolero", "acoustic", "vocal", "podcast", "talk", "news") -> SoundMode.VOCAL
            has("vinahouse", "electro", "edm", "house", "dubstep", "trap", "remix", "hip", "bass") -> SoundMode.EDM
            has("rock", "metal", "punk") -> SoundMode.ROCK
            has("classic", "jazz", "piano", "ambient") -> SoundMode.CLASSIC
            has("pop") -> SoundMode.POP
            else -> SoundMode.FLAT
        }
    }

    fun attach(sessionId: Int) {
        release()
        if (sessionId == 0) return
        // Một số đầu Android không hỗ trợ hiệu ứng: bỏ qua thay vì làm sập app.
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
    }

    fun apply(mode: SoundMode) {
        val p = preset(mode)
        val on = mode != SoundMode.FLAT
        runCatching {
            eq?.let { e ->
                val range = e.bandLevelRange
                for (i in 0 until e.numberOfBands) {
                    val hz = e.getCenterFreq(i.toShort()) / 1000f
                    val nearest = anchors.indices.minByOrNull { abs(ln(anchors[it] / hz)) } ?: 0
                    val level = (p.db[nearest] * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                    e.setBandLevel(i.toShort(), level.toShort())
                }
                e.enabled = on
            }
        }
        runCatching {
            bass?.let {
                it.setStrength(p.bass.toShort())
                it.enabled = on && p.bass > 0
            }
        }
        runCatching {
            loud?.let {
                it.setTargetGain(p.loud)
                it.enabled = p.loud > 0
            }
        }
    }

    fun release() {
        runCatching { eq?.release() }
        runCatching { bass?.release() }
        runCatching { loud?.release() }
        eq = null; bass = null; loud = null
    }
}
