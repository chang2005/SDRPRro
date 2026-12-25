package com.sdrpro.model

/**
 * 窗函数与等效噪声带宽。RBW 不是随手给的数，等于 bin 宽乘 ENBW。
 */
enum class WindowFunction(val label: String, val enbw: Double) {
    RECTANGULAR("矩形", 1.00),
    HANN("汉宁", 1.50),
    BLACKMAN_HARRIS("布莱克曼-哈里斯", 1.90),
    FLAT_TOP("平顶", 3.77),
}

/** 检波器决定"一个 bin 代表什么"，专业频谱必须能选。 */
enum class Detector(val label: String, val hint: String) {
    SAMPLE("采样", "取该 bin 最后一个采样，最快"),
    PEAK("正峰", "取最大值，找瞬态与毛刺"),
    NEGATIVE_PEAK("负峰", "取最小值，看噪声底"),
    RMS("RMS", "均方根，功率测量的默认选择"),
    AVERAGE("平均", "算术平均，曲线最平滑"),
}

data class SpectrumMarker(
    val id: String,
    val freqHz: Long,
    val label: String,
    val isDelta: Boolean = false,
    val referenceId: String? = null,
)

/**
 * 频谱工作台的完整参数。竖屏只暴露前四项，其余收进"频谱设置"抽屉。
 */
data class SpectrumSettings(
    val spanHz: Int,
    val fftSize: Int = 4096,
    val refLevelDbm: Float = -30f,
    val rangeDb: Float = 80f,
    val detector: Detector = Detector.RMS,
    val window: WindowFunction = WindowFunction.BLACKMAN_HARRIS,
    val averaging: Int = 4,
    val peakHold: Boolean = true,
    val minHold: Boolean = false,
    val markers: List<SpectrumMarker> = emptyList(),
) {
    val binHz: Double get() = spanHz.toDouble() / fftSize

    val rbwHz: Double get() = binHz * window.enbw

    val bottomDbm: Float get() = refLevelDbm - rangeDb

    /** 采集一帧至少要的采样率：留 25% 余量给抗混叠与边缘。 */
    fun minRateHz(): Int = (spanHz * 1.25).toInt()

    fun rateProblem(caps: DeviceCaps): String? =
        if (minRateHz() > caps.rateMaxHz) {
            "需要 ${minRateHz() / 1000} kSps，${caps.name} 最高 ${caps.rateMaxHz / 1000} kSps"
        } else {
            null
        }
}

/** 一个谱峰：位置、功率、突出度。 */
data class Peak(
    val index: Int,
    val freqHz: Long,
    val levelDbm: Float,
    val prominenceDb: Float,
)

object PeakSearch {

    /**
     * 局部极大值 + 突出度过滤。突出度取左右谷底中较大的那个，
     * 这样宽带的肩上小鼓包不会被当成独立信号。
     */
    fun find(
        trace: FloatArray,
        centerHz: Long,
        binHz: Double,
        maxPeaks: Int = 8,
        minProminenceDb: Float = 6f,
        floorDbm: Float = -120f,
    ): List<Peak> {
        if (trace.size < 3) return emptyList()
        val out = ArrayList<Peak>()
        for (i in 1 until trace.size - 1) {
            val v = trace[i]
            if (v <= trace[i - 1] || v < trace[i + 1]) continue
            if (v < floorDbm) continue

            var leftMin = v
            var j = i - 1
            while (j >= 0 && trace[j] <= v) {
                if (trace[j] < leftMin) leftMin = trace[j]
                j--
            }
            var rightMin = v
            var k = i + 1
            while (k < trace.size && trace[k] <= v) {
                if (trace[k] < rightMin) rightMin = trace[k]
                k++
            }
            val prominence = v - maxOf(leftMin, rightMin)
            if (prominence < minProminenceDb) continue

            val offset = (i - trace.size / 2.0) * binHz
            out.add(Peak(i, centerHz + offset.toLong(), v, prominence))
        }
        return out.sortedByDescending { it.levelDbm }.take(maxPeaks)
    }
}

/** 频谱的常用测量值，与 UI 无关，方便单测。 */
object TraceMath {

    fun noiseFloorDbm(trace: FloatArray): Float {
        if (trace.isEmpty()) return -120f
        val sorted = trace.copyOf()
        sorted.sort()
        return sorted[sorted.size / 2]
    }

    fun peakDbm(trace: FloatArray): Float = trace.maxOrNull() ?: -120f

    /** 信道功率：把 bin 功率线性相加。 */
    fun channelPowerDbm(trace: FloatArray, fromIndex: Int, toIndex: Int): Float {
        val lo = fromIndex.coerceAtLeast(0)
        val hi = toIndex.coerceAtMost(trace.size - 1)
        if (lo > hi) return -120f
        var sum = 0.0
        for (i in lo..hi) {
            sum += Math.pow(10.0, trace[i] / 10.0)
        }
        if (sum <= 0.0) return -120f
        return (10.0 * Math.log10(sum)).toFloat()
    }

    /**
     * 占用带宽：包含 percent 能量的区间宽度，返回 bin 数。
     * 专业频谱用它报 OBW，而不是靠肉眼估。
     */
    fun occupiedBins(trace: FloatArray, percent: Double = 0.99): Int {
        if (trace.isEmpty()) return 0
        val lin = DoubleArray(trace.size) { Math.pow(10.0, trace[it] / 10.0) }
        val total = lin.sum()
        if (total <= 0.0) return 0

        val lowTarget = total * (1.0 - percent) / 2.0
        val highTarget = total * (1.0 + percent) / 2.0
        var acc = 0.0
        var lo = 0
        var hi = trace.size - 1
        var foundLo = false
        var foundHi = false
        for (i in lin.indices) {
            acc += lin[i]
            if (!foundLo && acc >= lowTarget) {
                lo = i
                foundLo = true
            }
            if (!foundHi && acc >= highTarget) {
                hi = i
                foundHi = true
                break
            }
        }
        return (hi - lo + 1).coerceAtLeast(0)
    }
}
