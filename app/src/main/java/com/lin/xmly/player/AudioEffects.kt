package com.lin.xmly.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.lin.xmly.data.AudioEffectPreset
import com.lin.xmly.data.MAX_SKIP_SEC

/**
 * 音效预设（助眠/清澈人声/环绕）：系统 AudioEffect 挂在 ExoPlayer
 * 的 audioSession 上，均衡器按频段中心频率套增益曲线，环绕用
 * Virtualizer + BassBoost，人声再叠 LoudnessEnhancer 提响度。
 * 2026-12-29 lin 真机反馈「没有什么效果」：根源是清单缺
 * MODIFY_AUDIO_SETTINGS，均衡器创建直接抛异常被 runCatching 吞掉，
 * 且 applied 先记成功导致同预设再点也不重试。现已补权限、增益拉到
 * 明显可听（接近均衡器 ±15dB 上限）、创建失败不记 applied、
 * 起播时强制重挂。设备不支持某个效果时单独跳过，不影响播放。
 */
internal fun eqGainMb(preset: AudioEffectPreset, centerFreqHz: Int): Int = when (preset) {
    AudioEffectPreset.OFF -> 0
    // 助眠：高频大幅压下去（-12~-15dB），中频也收，整体闷柔像隔了层被子
    AudioEffectPreset.SLEEP -> when {
        centerFreqHz < 100 -> -600
        centerFreqHz < 400 -> -300
        centerFreqHz < 1000 -> -500
        centerFreqHz < 4000 -> -900
        centerFreqHz < 8000 -> -1300
        else -> -1500
    }
    // 清澈人声：1k-8k 大幅提（+9~+12dB），低频压掉浑浊
    AudioEffectPreset.VOCAL -> when {
        centerFreqHz < 100 -> -900
        centerFreqHz < 400 -> -600
        centerFreqHz < 1000 -> 500
        centerFreqHz < 4000 -> 1200
        centerFreqHz < 8000 -> 1000
        else -> 600
    }
    // 环绕：深 V 形（低高拉满、中频挖空）+ Virtualizer 拉开声场
    AudioEffectPreset.SURROUND -> when {
        centerFreqHz < 250 -> 1200
        centerFreqHz < 1000 -> -400
        centerFreqHz < 4000 -> -700
        centerFreqHz < 8000 -> 800
        else -> 1200
    }
}

internal fun virtualizerStrength(preset: AudioEffectPreset): Short =
    if (preset == AudioEffectPreset.SURROUND) 1000 else 0

internal fun bassBoostStrength(preset: AudioEffectPreset): Short =
    if (preset == AudioEffectPreset.SURROUND) 800 else 0

internal fun loudnessGainMb(preset: AudioEffectPreset): Int = when (preset) {
    AudioEffectPreset.VOCAL -> 600
    AudioEffectPreset.SURROUND -> 400
    else -> 0
}

class AudioEffectController(private val audioSessionId: () -> Int) {
    private var equalizer: Equalizer? = null
    private var virtualizer: Virtualizer? = null
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var applied: AudioEffectPreset? = null
    private var appliedSession: Int = 0

    /** force=true 时同预设也重挂（起播/session 变化后确保真生效）。 */
    fun apply(preset: AudioEffectPreset, force: Boolean = false) {
        val session = audioSessionId()
        if (!force && preset == applied && session == appliedSession) return
        if (session != appliedSession) releaseEffects()
        var ok = true
        runCatching {
            if (preset == AudioEffectPreset.OFF) {
                equalizer?.enabled = false
                virtualizer?.enabled = false
                bassBoost?.enabled = false
                loudness?.enabled = false
                return@runCatching
            }
            val eq = equalizer ?: Equalizer(0, session).also { equalizer = it }
            val range = eq.bandLevelRange
            for (band in 0 until eq.numberOfBands) {
                val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                val gain = eqGainMb(preset, freqHz)
                    .coerceIn(range[0].toInt(), range[1].toInt())
                eq.setBandLevel(band.toShort(), gain.toShort())
            }
            eq.enabled = true
        }.onFailure { ok = false }
        runCatching {
            val strength = virtualizerStrength(preset)
            if (strength > 0) {
                val v = virtualizer ?: Virtualizer(0, session).also { virtualizer = it }
                if (v.strengthSupported) v.setStrength(strength)
                v.enabled = true
            } else {
                virtualizer?.enabled = false
            }
        }
        runCatching {
            val strength = bassBoostStrength(preset)
            if (strength > 0) {
                val b = bassBoost ?: BassBoost(0, session).also { bassBoost = it }
                if (b.strengthSupported) b.setStrength(strength)
                b.enabled = true
            } else {
                bassBoost?.enabled = false
            }
        }
        runCatching {
            val gain = loudnessGainMb(preset)
            if (gain > 0) {
                val l = loudness ?: LoudnessEnhancer(session).also { loudness = it }
                l.setTargetGain(gain)
                l.enabled = true
            } else {
                loudness?.enabled = false
            }
        }
        // 创建失败不记 applied，下次切换/起播还会重试，不假装生效
        if (ok) {
            applied = preset
            appliedSession = session
        }
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { virtualizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudness?.release() }
        equalizer = null; virtualizer = null; bassBoost = null; loudness = null
        applied = null
    }

    fun release() {
        releaseEffects()
        appliedSession = 0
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
