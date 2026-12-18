package com.bettertube.app.ui.components.player

import android.media.audiofx.Equalizer
import androidx.annotation.StringRes
import com.bettertube.app.R
import kotlin.math.abs
import kotlin.math.roundToInt

enum class EqPresetIcon {
    Custom,
    Bass,
    Vocal,
    Treble,
    Normal,
    Pop,
    HipHop,
    Rock,
    Electronic,
    HeavyMetal,
    RnB,
    Folk,
    Dance,
    Jazz,
    Classic,
    Latin,
}

data class EqPreset(
    val index: Int,
    val name: String,
    @StringRes val labelRes: Int?,
    val bandsDb: List<Int>,
    val icon: EqPresetIcon,
)

val EQ_FREQUENCY_LABELS = listOf("31", "63", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")
private val EQ_FREQUENCY_HZ = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

val LARK_EQ_PRESETS =
    listOf(
        EqPreset(0, "Custom", null, listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0), EqPresetIcon.Custom),
        EqPreset(1, "Bass booster", null, listOf(5, 5, 3, 1, 0, 0, 0, 0, 0, 0), EqPresetIcon.Bass),
        EqPreset(2, "Vocal booster", null, listOf(0, 0, 0, 0, 1, 4, 3, 4, 0, 0), EqPresetIcon.Vocal),
        EqPreset(3, "Treble booster", null, listOf(0, 0, 0, 0, 0, 1, 2, 2, 3, 5), EqPresetIcon.Treble),
        EqPreset(4, "Normal", null, listOf(3, 1, 1, 0, -1, 0, 0, 0, 1, 1), EqPresetIcon.Normal),
        EqPreset(5, "Pop", null, listOf(-1, 1, 3, 4, 3, 0, -1, -1, 1, 2), EqPresetIcon.Pop),
        EqPreset(6, "HipHop", null, listOf(5, 5, 3, 0, -2, -2, 2, 3, 4, 4), EqPresetIcon.HipHop),
        EqPreset(7, "Rock", null, listOf(4, 3, 2, 0, -1, -1, 2, 4, 5, 5), EqPresetIcon.Rock),
        EqPreset(8, "Electronic", null, listOf(4, 7, 6, -1, -2, 0, 5, 8, 3, 5), EqPresetIcon.Electronic),
        EqPreset(9, "Heavy metal", null, listOf(3, 2, 4, 2, -2, 1, 4, 6, 4, 3), EqPresetIcon.HeavyMetal),
        EqPreset(10, "R&B", null, listOf(3, 6, 4, 1, -2, -1, 2, 3, 3, 4), EqPresetIcon.RnB),
        EqPreset(11, "Folk", null, listOf(2, 1, 0, 2, 1, 0, 2, 3, 2, 1), EqPresetIcon.Folk),
        EqPreset(12, "Dance", null, listOf(5, 5, 4, 2, 1, 3, 4, 3, 2, 0), EqPresetIcon.Dance),
        EqPreset(13, "Jazz", null, listOf(3, 3, 2, 0, -1, -1, 0, 2, 3, 4), EqPresetIcon.Jazz),
        EqPreset(14, "Classic", null, listOf(0, 1, -2, 0, -1, 0, 2, -2, -2, 3), EqPresetIcon.Classic),
        EqPreset(15, "Latin", null, listOf(4, 3, 1, 0, -1, -1, 0, 2, 4, 5), EqPresetIcon.Latin),
    )

fun parseCustomEqBands(encoded: String): List<Int> {
    val parsed =
        encoded.split(',')
            .mapNotNull { it.trim().toIntOrNull()?.coerceIn(-12, 12) }
    return if (parsed.size == 10) parsed else List(10) { 0 }
}

fun resolveEqBandsForSelection(presetIndex: Int, customEncoded: String): List<Int> =
    resolveEqBandsForSelection(presetIndex, parseCustomEqBands(customEncoded))

fun resolveEqBandsForSelection(presetIndex: Int, customBands: List<Int>): List<Int> {
    val safeIndex = presetIndex.coerceIn(0, LARK_EQ_PRESETS.lastIndex)
    return if (safeIndex == 0) {
        if (customBands.size == 10) customBands.map { it.coerceIn(-12, 12) }
        else List(10) { 0 }
    } else {
        LARK_EQ_PRESETS[safeIndex].bandsDb
    }
}

class AndroidEqualizerController {
    private var equalizer: Equalizer? = null
    private var attachedSessionId: Int = -1

    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (attachedSessionId == audioSessionId && equalizer != null) return
        release()
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            equalizer = eq
            attachedSessionId = audioSessionId
        }
    }

    fun apply(enabled: Boolean, bandsDb: List<Int>) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = enabled
            if (!enabled) return@runCatching
            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range.getOrElse(0) { (-1500).toShort() }.toInt()
            val maxMb = range.getOrElse(1) { 1500.toShort() }.toInt()
            for (band in 0 until numBands) {
                val bandShort = band.toShort()
                val centerHz = (eq.getCenterFreq(bandShort) / 1000).coerceAtLeast(20)
                val nearestUiIdx =
                    EQ_FREQUENCY_HZ.indices.minByOrNull { idx ->
                        abs(EQ_FREQUENCY_HZ[idx] - centerHz)
                    } ?: 0
                val uiDb = bandsDb.getOrElse(nearestUiIdx) { 0 }.coerceIn(-12, 12)
                val fraction = uiDb / 12f
                val targetMb =
                    if (fraction >= 0f) (fraction * maxMb).roundToInt()
                    else (-fraction * minMb).roundToInt()
                eq.setBandLevel(bandShort, targetMb.coerceIn(minMb, maxMb).toShort())
            }
        }
    }

    fun release() {
        runCatching { equalizer?.enabled = false }
        runCatching { equalizer?.release() }
        equalizer = null
        attachedSessionId = -1
    }
}
