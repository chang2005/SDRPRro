package com.sdrpro.model

enum class GainMode { DISCRETE, CONTINUOUS }

/**
 * 设备能力描述。界面里所有"能不能"的分支都从这里读，不允许在 UI 层写死。
 * 尤其是 [canTx]：它决定底栏是否存在"发射"入口、模式卡片是否置灰。
 */
data class DeviceCaps(
    val name: String,
    val driver: String,
    val serial: String? = null,
    val freqMinHz: Long,
    val freqMaxHz: Long,
    val rateMinHz: Int,
    val rateMaxHz: Int,
    val rateDefaultHz: Int,
    val bitDepth: Int,
    val canTx: Boolean,
    val fullDuplex: Boolean = false,
    val gainMode: GainMode = GainMode.CONTINUOUS,
    val gainStepsDb: List<Double> = emptyList(),
    val gainMinDb: Double = 0.0,
    val gainMaxDb: Double = 0.0,
    val hasBiasTee: Boolean = false,
    val hasDirectSample: Boolean = false,
    val hasOffsetTune: Boolean = false,
    val hasPpm: Boolean = false,
) {
    fun supportsFreq(hz: Long): Boolean = hz in freqMinHz..freqMaxHz

    fun supportsRate(hz: Int): Boolean = hz in rateMinHz..rateMaxHz

    fun clampRate(hz: Int): Int = hz.coerceIn(rateMinHz, rateMaxHz)

    /** 离散增益：取不超过目标值的最近档，和驱动行为一致。 */
    fun nearestGain(db: Double): Double =
        if (gainMode == GainMode.CONTINUOUS) db.coerceIn(gainMinDb, gainMaxDb)
        else gainStepsDb.lastOrNull { it <= db + 0.05 } ?: gainStepsDb.first()
}

object Devices {
    /** R820T2 的 29 个真实增益档，来自驱动表，不做插值。 */
    val R820T2_STEPS = listOf(
        0.0, 0.9, 1.4, 2.7, 3.7, 7.7, 8.7, 12.5, 14.4, 15.7,
        16.6, 19.7, 20.7, 22.9, 25.4, 28.0, 29.7, 32.8, 33.8, 36.4,
        37.2, 38.6, 40.2, 42.1, 43.4, 43.9, 44.5, 48.0, 49.6,
    )

    val RTL_SDR = DeviceCaps(
        name = "RTL-SDR",
        driver = "rtl2832",
        freqMinHz = 24_000_000L,
        freqMaxHz = 1_766_000_000L,
        rateMinHz = 250_000,
        rateMaxHz = 3_200_000,
        rateDefaultHz = 2_400_000,
        bitDepth = 8,
        canTx = false,
        fullDuplex = false,
        gainMode = GainMode.DISCRETE,
        gainStepsDb = R820T2_STEPS,
        gainMinDb = 0.0,
        gainMaxDb = 49.6,
        hasBiasTee = true,
        hasDirectSample = true,
        hasOffsetTune = true,
        hasPpm = true,
    )

    val PLUTO = DeviceCaps(
        name = "PlutoSDR",
        driver = "iio-usb",
        freqMinHz = 70_000_000L,
        freqMaxHz = 6_000_000_000L,
        rateMinHz = 520_833,
        rateMaxHz = 61_440_000,
        rateDefaultHz = 6_000_000,
        bitDepth = 12,
        canTx = true,
        fullDuplex = true,
        gainMode = GainMode.CONTINUOUS,
        gainMinDb = -3.0,
        gainMaxDb = 71.0,
    )
}
