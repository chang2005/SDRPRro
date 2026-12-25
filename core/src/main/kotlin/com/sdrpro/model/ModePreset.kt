package com.sdrpro.model

enum class Demod(val label: String) {
    AM("AM"), NFM("NFM"), WFM("WFM"), USB("USB"), LSB("LSB"), CW("CW"),
    OOK("OOK"), FSK("FSK"), PSK("PSK"), IQ("IQ"),
}

enum class ModeGroup(val label: String) {
    BROADCAST("广播"),
    AVIATION("航空"),
    MARINE("海事"),
    AMATEUR("业余"),
    WALKIE("对讲"),
    ISM("433 / 315 ISM"),
    PAGER("寻呼"),
    IOT("物联网"),
    SAT("卫星 / 气象"),
    OTHER("其他"),
}

/**
 * 模式 = 预设包：频率 + 带宽 + 解调 + 解码器 + 步进 + 采样率下限。
 * 用户点的是场景（"433 门铃"），不是解调器名字。
 */
data class ModePreset(
    val id: String,
    val name: String,
    val group: ModeGroup,
    val freqHz: Long,
    val spanHz: Int,
    val demod: Demod,
    val decoder: String? = null,
    val stepHz: Int = 25_000,
    val minRateHz: Int = 1_024_000,
    val needsTx: Boolean = false,
    val hint: String = "",
) {
    /** 返回不可用原因；null 表示当前设备可用。 */
    fun check(caps: DeviceCaps): String? = when {
        needsTx && !caps.canTx -> "${caps.name} 不支持发射"
        !caps.supportsFreq(freqHz) -> "超出 ${caps.name} 的频率范围"
        minRateHz > caps.rateMaxHz -> "${caps.name} 最高 ${caps.rateMaxHz / 1000} kSps，不足 ${minRateHz / 1000} kSps"
        else -> null
    }
}
