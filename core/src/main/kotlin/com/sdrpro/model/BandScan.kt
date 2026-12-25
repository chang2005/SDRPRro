package com.sdrpro.model

/** 逐信道扫描 vs 全带找峰，是两种完全不同的用法。 */
enum class ScanMode(val label: String, val hint: String) {
    CHANNEL("逐信道", "按步进一个个跳，适合已知信道间隔的业务"),
    SPAN("全带找峰", "一次采全带，在频谱上找峰，适合未知信号"),
}

data class ScanPlan(
    val startHz: Long,
    val stopHz: Long,
    val stepHz: Int,
    val dwellMs: Int = 120,
    val squelchDbm: Float = -80f,
    val mode: ScanMode = ScanMode.CHANNEL,
    val name: String = "",
) {
    val spanHz: Long get() = (stopHz - startHz).coerceAtLeast(0L)

    val channels: Int get() = if (stepHz <= 0) 0 else (spanHz / stepHz).toInt() + 1

    /** 逐信道扫描至少要步进的三倍采样率，SPAN 模式要覆盖整段。 */
    fun minRateHz(): Int =
        if (mode == ScanMode.SPAN) spanHz.toInt().coerceAtLeast(1_024_000)
        else maxOf(stepHz * 3, 512_000)

    fun channelAt(index: Int): Long = startHz + stepHz.toLong() * index

    /** 单次全扫的时间，用来告诉用户"扫完这段要多久"。 */
    fun sweepMs(): Int = channels * dwellMs

    fun check(caps: DeviceCaps): String? = when {
        startHz >= stopHz -> "起始频率必须小于终止频率"
        stepHz <= 0 -> "步进必须大于 0"
        stopHz > caps.freqMaxHz -> "终止频率超出 ${caps.name} 上限"
        startHz < caps.freqMinHz -> "起始频率低于 ${caps.name} 下限"
        minRateHz() > caps.rateMaxHz -> "${caps.name} 带宽不足，无法覆盖这一段"
        else -> null
    }
}

/** 扫描状态机：只管游标、命中与进度，不碰设备。 */
class ScanRun(val plan: ScanPlan) {

    var index: Int = 0
        private set
    var sweeps: Int = 0
        private set
    var hits: Int = 0
        private set

    val currentHz: Long get() = plan.channelAt(index)

    val progress: Float
        get() = if (plan.channels <= 1) 1f
        else index.toFloat() / (plan.channels - 1).toFloat()

    /** 记录当前信道电平，返回是否命中。 */
    fun record(levelDbm: Float): Boolean {
        val hit = levelDbm >= plan.squelchDbm
        if (hit) hits++
        return hit
    }

    fun advance() {
        index += 1
        if (index >= plan.channels.coerceAtLeast(1)) {
            index = 0
            sweeps += 1
        }
    }

    fun reset() {
        index = 0
        sweeps = 0
        hits = 0
    }
}

/** 内置扫描预设，覆盖最常被搜的几段。 */
object ScanPresets {

    val all: List<ScanPlan> = listOf(
        ScanPlan(118_000_000L, 136_975_000L, 8_333, 90, -85f, ScanMode.CHANNEL, "空管 VHF"),
        ScanPlan(225_000_000L, 400_000_000L, 25_000, 90, -85f, ScanMode.CHANNEL, "空管 UHF"),
        ScanPlan(409_750_000L, 410_000_000L, 12_500, 150, -90f, ScanMode.CHANNEL, "409 公众对讲"),
        ScanPlan(446_006_250L, 446_193_750L, 12_500, 150, -90f, ScanMode.CHANNEL, "PMR446"),
        ScanPlan(433_050_000L, 434_790_000L, 25_000, 120, -82f, ScanMode.CHANNEL, "433 ISM"),
        ScanPlan(26_965_000L, 27_405_000L, 10_000, 150, -85f, ScanMode.CHANNEL, "CB 40 信道"),
        ScanPlan(156_050_000L, 162_025_000L, 25_000, 120, -88f, ScanMode.CHANNEL, "海事 VHF"),
        ScanPlan(145_000_000L, 145_800_000L, 12_500, 150, -95f, ScanMode.CHANNEL, "业余 2m 中继"),
        ScanPlan(430_000_000L, 440_000_000L, 12_500, 150, -95f, ScanMode.CHANNEL, "业余 70cm 中继"),
        ScanPlan(138_000_000L, 174_000_000L, 12_500, 100, -88f, ScanMode.CHANNEL, "寻呼 138-174"),
        ScanPlan(450_000_000L, 470_000_000L, 12_500, 120, -88f, ScanMode.CHANNEL, "铁路 450-470"),
        ScanPlan(87_500_000L, 108_000_000L, 100_000, 200, -80f, ScanMode.SPAN, "FM 广播找台"),
        ScanPlan(2_400_000_000L, 2_483_500_000L, 1_000_000, 150, -80f, ScanMode.SPAN, "2.4G 全带"),
    )

    fun named(name: String): ScanPlan? = all.firstOrNull { it.name == name }
}
