package com.lin.xmly.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.lin.xmly.data.AudioEffectPreset

/**
 * 音效预设（助眠/清澈人声/环绕）：系统 AudioEffect 挂在 ExoPlayer
 * 的 audioSession 上，均衡器按频段中心频率套增益曲线，环绕用
 * Virtualizer，人声再叠 LoudnessEnhancer 提响度。设备不支持某个
 * 效果时单独跳过，不影响播放；全部 runCatching，音效不能拖垮播放。
 */
internal fun eqGainMb(preset: AudioEffectPreset, centerFreqHz: Int): Int = when (preset) {
    AudioEffectPreset.OFF -> 0
    // 助眠：压高频刺耳声与低频隆隆声，整体柔和
    AudioEffectPreset.SLEEP -> when {
        centerFreqHz < 100 -> -300
        centerFreqHz < 400 -> -100
        centerFreqHz < 4000 -> -200
        centerFreqHz < 8000 -> -600
        else -> -900
    }
    // 清澈人声：提 1k-8k 人声清晰度，压低频浑浊
    AudioEffectPreset.VOCAL -> when {
        centerFreqHz < 100 -> -400
        centerFreqHz < 400 -> -200
        centerFreqHz < 1000 -> 200
        centerFreqHz < 4000 -> 500
        centerFreqHz < 8000 -> 400
        else -> 200
    }
    // 环绕：轻微 V 形 + Virtualizer 拉开声场
    AudioEffectPreset.SURROUND -> when {
        centerFreqHz < 250 -> 300
        centerFreqHz < 1000 -> -100
        centerFreqHz < 4000 -> -200
        else -> 300
    }
}

internal fun virtualizerStrength(preset: AudioEffectPreset): Short =
    if (preset == AudioEffectPreset.SURROUND) 700 else 0

internal fun loudnessGainMb(preset: AudioEffectPreset): Int =
    if (preset == AudioEffectPreset.VOCAL) 200 else 0

class AudioEffectController(private val audioSessionId: Int) {
    private var equalizer: Equalizer? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var applied: AudioEffectPreset? = null

    fun apply(preset: AudioEffectPreset) {
        if (preset == applied) return
        applied = preset
        runCatching {
            if (preset == AudioEffectPreset.OFF) {
                equalizer?.enabled = false
                virtualizer?.enabled = false
                loudness?.enabled = false
                return
            }
            val eq = equalizer ?: Equalizer(0, audioSessionId).also { equalizer = it }
            val range = eq.bandLevelRange
            for (band in 0 until eq.numberOfBands) {
                val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                val gain = eqGainMb(preset, freqHz)
                    .coerceIn(range[0].toInt(), range[1].toInt())
                eq.setBandLevel(band.toShort(), gain.toShort())
            }
            eq.enabled = true
        }
        runCatching {
            val strength = virtualizerStrength(preset)
            if (strength > 0) {
                val v = virtualizer ?: Virtualizer(0, audioSessionId).also { virtualizer = it }
                if (v.strengthSupported) v.setStrength(strength)
                v.enabled = true
            } else {
                virtualizer?.enabled = false
            }
        }
        runCatching {
            val gain = loudnessGainMb(preset)
            if (gain > 0) {
                val l = loudness ?: LoudnessEnhancer(audioSessionId).also { loudness = it }
                l.setTargetGain(gain)
                l.enabled = true
            } else {
                loudness?.enabled = false
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudness?.release() }
        equalizer = null; virtualizer = null; loudness = null
        applied = null
    }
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
