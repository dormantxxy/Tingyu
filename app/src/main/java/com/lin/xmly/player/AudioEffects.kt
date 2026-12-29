package com.lin.xmly.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import com.lin.xmly.data.AudioEffectPreset
import com.lin.xmly.data.MAX_SKIP_SEC
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * 音效预设（助眠/清澈人声/环绕）：系统 AudioEffect 挂在 ExoPlayer
 * 的 audioSession 上。2026-12-29 细化：上一版为证明「有效果」把
 * 增益拉到接近 ±15dB 上限、频段之间阶梯跳变，听感粗糙（助眠闷死、
 * 人声刺、环绕轰头）。现改成锚点曲线按对数频率平滑插值，增益收回
 * 适度范围但仍明显可听；切换预设时 320ms 平滑过渡，不突变、不咔哒。
 * 设备不支持某个效果时单独跳过，不影响播放；均衡器创建失败不记
 * applied，下次切换/起播重试，不假装生效（清单需
 * MODIFY_AUDIO_SETTINGS，缺了创建直接抛异常）。
 */

// 锚点：中心频率 Hz -> 增益 mB。相邻锚点间按 log2(频率) 线性插值，
// 任意频段数（5 段/10 段）的设备拿到的都是一条连续曲线。
private val EQ_ANCHORS: Map<AudioEffectPreset, List<Pair<Int, Int>>> = mapOf(
    // 助眠：低频基本不动保人声厚度，1k 起高频渐进收柔，
    // 8k -8dB 去刺耳、16k -11dB 沉下去，但不闷死听不清词。
    AudioEffectPreset.SLEEP to listOf(
        60 to -100, 250 to 0, 500 to -100, 1000 to -200,
        2000 to -350, 4000 to -550, 8000 to -800,
        12000 to -1000, 16000 to -1100,
    ),
    // 清澈人声：收低频浑浊（60Hz -6dB），500Hz 起渐进抬，
    // 3.5k 临场感峰值 +4dB，齿音区回落防刺，极高频只轻抬。
    AudioEffectPreset.VOCAL to listOf(
        60 to -600, 125 to -400, 250 to -200, 500 to -50,
        1000 to 150, 2000 to 300, 3500 to 400, 6000 to 300,
        10000 to 150, 16000 to 50,
    ),
    // 环绕：浅微笑曲线，低高轻抬、中频只微凹不挖空，
    // 人声不退远；声场主要靠 Virtualizer 适度拉开。
    AudioEffectPreset.SURROUND to listOf(
        60 to 350, 125 to 250, 250 to 100, 500 to -50,
        1000 to -100, 2000 to -100, 4000 to 50, 8000 to 250,
        12000 to 350, 16000 to 300,
    ),
)

internal fun eqGainMb(preset: AudioEffectPreset, centerFreqHz: Int): Int {
    val anchors = EQ_ANCHORS[preset] ?: return 0
    if (centerFreqHz <= anchors.first().first) return anchors.first().second
    if (centerFreqHz >= anchors.last().first) return anchors.last().second
    val idx = anchors.indexOfFirst { it.first >= centerFreqHz }
    val (f1, g1) = anchors[idx - 1]
    val (f2, g2) = anchors[idx]
    // 对数频率轴插值：倍频程内均匀过渡，不出现阶梯
    val t = ln(centerFreqHz.toDouble() / f1) / ln(f2.toDouble() / f1)
    return (g1 + (g2 - g1) * t).roundToInt()
}

// 强度都收回适度值：拉满的虚拟环绕/低音在耳机上发虚轰头。
internal fun virtualizerStrength(preset: AudioEffectPreset): Short =
    if (preset == AudioEffectPreset.SURROUND) 650 else 0

internal fun bassBoostStrength(preset: AudioEffectPreset): Short =
    if (preset == AudioEffectPreset.SURROUND) 350 else 0

internal fun loudnessGainMb(preset: AudioEffectPreset): Int = when (preset) {
    AudioEffectPreset.VOCAL -> 250
    AudioEffectPreset.SURROUND -> 150
    else -> 0
}

/** 过渡插值：fraction 0..1，smoothstep 缓入缓出，切换不突变。 */
internal fun rampValue(start: Int, target: Int, fraction: Float): Int {
    val t = fraction.coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return (start + (target - start) * eased).roundToInt()
}

class AudioEffectController(private val audioSessionId: () -> Int) {
    private var equalizer: Equalizer? = null
    private var virtualizer: Virtualizer? = null
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var applied: AudioEffectPreset? = null
    private var appliedSession: Int = 0

    // 当前实际值（过渡起点），与目标之间平滑爬升
    private var currentBandMb: IntArray = IntArray(0)
    private var currentVirtualizer = 0
    private var currentBass = 0
    private var currentLoudness = 0

    private val handler = Handler(Looper.getMainLooper())
    private var rampGeneration = 0

    /** force=true 时同预设也确保挂载（起播/session 变化后确保真生效）。 */
    fun apply(preset: AudioEffectPreset, force: Boolean = false) {
        val session = audioSessionId()
        val sessionChanged = session != appliedSession
        if (sessionChanged) releaseEffects()
        if (!force && preset == applied && !sessionChanged) return
        // 同预设同 session 的 force 只确保开关状态，不重跑过渡
        if (force && preset == applied && !sessionChanged && equalizer != null) {
            runCatching { equalizer?.enabled = preset != AudioEffectPreset.OFF }
            return
        }
        // 首次挂载/session 刚换：直接到位；播放中切换才平滑过渡
        val snap = applied == null || sessionChanged
        var ok = true
        var targetBands = IntArray(0)
        runCatching {
            if (preset == AudioEffectPreset.OFF && currentBandMb.all { it == 0 }) {
                equalizer?.enabled = false
                return@runCatching
            }
            val eq = equalizer ?: Equalizer(0, session).also { equalizer = it }
            val range = eq.bandLevelRange
            targetBands = IntArray(eq.numberOfBands.toInt()) { band ->
                val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                eqGainMb(preset, freqHz)
                    .coerceIn(range[0].toInt(), range[1].toInt())
            }
        }.onFailure { ok = false }
        val targetVirtualizer = virtualizerStrength(preset).toInt()
        val targetBass = bassBoostStrength(preset).toInt()
        val targetLoudness = loudnessGainMb(preset)
        // 目标或当前非零才需要对应效果器（关掉时也要留着爬回 0）
        if (targetVirtualizer > 0 || currentVirtualizer > 0) {
            runCatching {
                if (virtualizer == null) virtualizer = Virtualizer(0, session)
            }
        }
        if (targetBass > 0 || currentBass > 0) {
            runCatching {
                if (bassBoost == null) bassBoost = BassBoost(0, session)
            }
        }
        if (targetLoudness > 0 || currentLoudness > 0) {
            runCatching {
                if (loudness == null) loudness = LoudnessEnhancer(session)
            }
        }
        val startBands = IntArray(targetBands.size) { i ->
            currentBandMb.getOrElse(i) { 0 }
        }
        val startVirtualizer = currentVirtualizer
        val startBass = currentBass
        val startLoudness = currentLoudness
        val generation = ++rampGeneration
        val steps = if (snap) 1 else RAMP_STEPS
        fun step(index: Int) {
            if (generation != rampGeneration) return
            val fraction = index.toFloat() / steps
            val bands = IntArray(targetBands.size) { i ->
                rampValue(startBands[i], targetBands[i], fraction)
            }
            currentBandMb = bands
            currentVirtualizer = rampValue(startVirtualizer, targetVirtualizer, fraction)
            currentBass = rampValue(startBass, targetBass, fraction)
            currentLoudness = rampValue(startLoudness, targetLoudness, fraction)
            pushToEffects(preset, bands)
            if (index < steps) {
                handler.postDelayed({ step(index + 1) }, RAMP_STEP_MS)
            }
        }
        step(if (snap) steps else 1)
        // 创建失败不记 applied，下次切换/起播还会重试，不假装生效
        if (ok) {
            applied = preset
            appliedSession = session
        }
    }

    private fun pushToEffects(preset: AudioEffectPreset, bands: IntArray) {
        runCatching {
            val eq = equalizer ?: return@runCatching
            if (bands.isEmpty()) {
                eq.enabled = false
                return@runCatching
            }
            bands.forEachIndexed { band, gain ->
                eq.setBandLevel(band.toShort(), gain.toShort())
            }
            // 爬回全 0 且目标原声时才关，其余时间保持开启
            eq.enabled = preset != AudioEffectPreset.OFF || bands.any { it != 0 }
        }
        runCatching {
            val v = virtualizer ?: return@runCatching
            if (currentVirtualizer > 0) {
                if (v.strengthSupported) v.setStrength(currentVirtualizer.toShort())
                v.enabled = true
            } else {
                v.enabled = false
            }
        }
        runCatching {
            val b = bassBoost ?: return@runCatching
            if (currentBass > 0) {
                if (b.strengthSupported) b.setStrength(currentBass.toShort())
                b.enabled = true
            } else {
                b.enabled = false
            }
        }
        runCatching {
            val l = loudness ?: return@runCatching
            if (currentLoudness > 0) {
                l.setTargetGain(currentLoudness)
                l.enabled = true
            } else {
                l.enabled = false
            }
        }
    }

    private fun releaseEffects() {
        rampGeneration++
        runCatching { equalizer?.release() }
        runCatching { virtualizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudness?.release() }
        equalizer = null; virtualizer = null; bassBoost = null; loudness = null
        applied = null
        currentBandMb = IntArray(0)
        currentVirtualizer = 0; currentBass = 0; currentLoudness = 0
    }

    fun release() {
        releaseEffects()
        appliedSession = 0
    }

    private companion object {
        const val RAMP_STEPS = 8
        const val RAMP_STEP_MS = 40L
    }
}

/** 自定义跳过秒数解析：只收数字，空/非法返回 null，超上限截到上限。 */
internal fun parseSkipSeconds(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || !trimmed.all { it.isDigit() }) return null
    return trimmed.toLongOrNull()?.coerceIn(0, MAX_SKIP_SEC.toLong())?.toInt()
}

/** 跳过片头：起播位置在片头内且跳过后不越过片尾区时，跳到片头秒。 */
internal fun applySkipIntro(resumeMs: Long, durationMs: Long, skipIntroSec: Int): Long {
    if (skipIntroSec <= 0) return resumeMs
    val target = skipIntroSec * 1000L
    if (resumeMs >= target) return resumeMs
    // 短集（时长不超过片头+10 秒）不跳，别把整集跳没
    if (durationMs in 1..(target + 10_000)) return resumeMs
    return target
}

/** 跳过片尾判定：剩余时长进入片尾区且已播过一半才算，避免短集误跳。 */
internal fun shouldSkipOutro(
    positionMs: Long,
    durationMs: Long,
    skipOutroSec: Int,
): Boolean {
    if (skipOutroSec <= 0 || durationMs <= 0) return false
    val remaining = durationMs - positionMs
    return remaining in 1..(skipOutroSec * 1000L) && positionMs > durationMs / 2
}
