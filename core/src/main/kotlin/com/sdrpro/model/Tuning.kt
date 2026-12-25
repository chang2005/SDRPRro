package com.sdrpro.model

import kotlin.math.abs

/**
 * 调谐步进。除了手输频率，还要能一格一格走；步进必须显式可选，
 * 而不是由设备或界面随手给一个数字。
 */
enum class TuneStep(val hz: Long, val label: String) {
    HZ_1(1L, "1 Hz"),
    HZ_10(10L, "10 Hz"),
    HZ_100(100L, "100 Hz"),
    KHZ_1(1_000L, "1 kHz"),
    KHZ_2_5(2_500L, "2.5 kHz"),
    KHZ_5(5_000L, "5 kHz"),
    KHZ_6_25(6_250L, "6.25 kHz"),
    KHZ_8_33(8_333L, "8.33 kHz"),
    KHZ_9(9_000L, "9 kHz"),
    KHZ_10(10_000L, "10 kHz"),
    KHZ_12_5(12_500L, "12.5 kHz"),
    KHZ_25(25_000L, "25 kHz"),
    KHZ_50(50_000L, "50 kHz"),
    KHZ_100(100_000L, "100 kHz"),
    MHZ_1(1_000_000L, "1 MHz"),
    ;

    companion object {
        val DEFAULT: TuneStep = KHZ_1

        fun nearest(hz: Long): TuneStep = entries.minByOrNull { abs(it.hz - hz) } ?: DEFAULT

        /** 按业务给默认步进：航空 8.33、海事 25、CB 10、短波 1 kHz。 */
        fun forBand(freqHz: Long): TuneStep = when {
            freqHz in 118_000_000L..136_975_000L -> KHZ_8_33
            freqHz in 225_000_000L..400_000_000L -> KHZ_25
            freqHz in 26_965_000L..27_405_000L -> KHZ_10
            freqHz in 156_000_000L..174_000_000L -> KHZ_25
            freqHz < 30_000_000L -> KHZ_1
            freqHz < 300_000_000L -> KHZ_12_5
            else -> KHZ_25
        }
    }
}

/**
 * 频率手输。用户会输入 433.92、433920k、1090M、145 500 000、7.074 MHz 这些形式，
 * 一律要能解析；解析失败要给出可读原因，而不是静默回到原值。
 */
object FrequencyInput {

    const val MIN_HZ: Long = 1_000L
    const val MAX_HZ: Long = 6_000_000_000L

    enum class Unit(val factor: Double, val label: String) {
        HZ(1.0, "Hz"),
        KHZ(1_000.0, "kHz"),
        MHZ(1_000_000.0, "MHz"),
        GHZ(1_000_000_000.0, "GHz"),
    }

    sealed class Result {
        data class Ok(val hz: Long, val display: String, val unit: Unit) : Result()
        data class Err(val reason: String) : Result()
    }

    fun parse(
        raw: String,
        defaultUnit: Unit = Unit.MHZ,
        caps: DeviceCaps? = null,
    ): Result {
        val cleaned = raw
            .replace(" ", "")
            .replace("\u3000", "")
            .replace("_", "")
            .replace(",", ".")
            .replace("，", ".")
            .replace("。", ".")
        if (cleaned.isEmpty()) return Result.Err("请输入频率")

        val lower = cleaned.lowercase()
        val unit = when {
            lower.endsWith("ghz") || lower.endsWith("g") || lower.endsWith("吉") -> Unit.GHZ
            lower.endsWith("mhz") || lower.endsWith("m") || lower.endsWith("兆") -> Unit.MHZ
            lower.endsWith("khz") || lower.endsWith("k") || lower.endsWith("千") -> Unit.KHZ
            lower.endsWith("hz") || lower.endsWith("赫") -> Unit.HZ
            else -> defaultUnit
        }
        val body = dropUnit(lower)
        val value = body.toDoubleOrNull() ?: return Result.Err("无法识别的数字：$raw")
        if (value <= 0.0) return Result.Err("频率必须大于 0")

        val hz = Math.round(value * unit.factor)
        if (hz < MIN_HZ) return Result.Err("低于最小可调频率 ${format(MIN_HZ)}")
        if (hz > MAX_HZ) return Result.Err("高于最大可调频率 ${format(MAX_HZ)}")
        if (caps != null && !caps.supportsFreq(hz)) {
            return Result.Err(
                "${caps.name} 只覆盖 ${compact(caps.freqMinHz)} – ${compact(caps.freqMaxHz)}",
            )
        }
        return Result.Ok(hz, format(hz), unit)
    }

    /** 步进增减，并在设备范围内钳位。 */
    fun nudge(currentHz: Long, step: TuneStep, direction: Int, caps: DeviceCaps): Long {
        val next = currentHz + step.hz * direction
        return next.coerceIn(caps.freqMinHz, caps.freqMaxHz)
    }

    fun format(hz: Long): String {
        if (hz >= 1_000_000L) {
            val mhz = hz / 1_000_000L
            val khz = (hz % 1_000_000L) / 1_000L
            val rest = hz % 1_000L
            return "$mhz.${pad3(khz)} ${pad3(rest)} MHz"
        }
        if (hz >= 1_000L) {
            val khz = hz / 1_000L
            val rest = hz % 1_000L
            return "$khz.${pad3(rest)} kHz"
        }
        return "$hz Hz"
    }

    fun compact(hz: Long): String {
        if (hz >= 1_000_000L) {
            val mhz = hz / 1_000_000L
            val khz = (hz % 1_000_000L) / 1_000L
            return if (khz == 0L) "$mhz MHz" else "$mhz.${pad3(khz)} MHz"
        }
        if (hz >= 1_000L) {
            val khz = hz / 1_000L
            val rest = hz % 1_000L
            return if (rest == 0L) "$khz kHz" else "$khz.${pad3(rest)} kHz"
        }
        return "$hz Hz"
    }

    private fun dropUnit(s: String): String = s
        .removeSuffix("ghz")
        .removeSuffix("mhz")
        .removeSuffix("khz")
        .removeSuffix("hz")
        .removeSuffix("吉")
        .removeSuffix("兆")
        .removeSuffix("千")
        .removeSuffix("赫")
        .removeSuffix("g")
        .removeSuffix("m")
        .removeSuffix("k")

    private fun pad3(v: Long): String = v.toString().padStart(3, '0')
}
