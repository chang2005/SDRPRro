package com.sdrpro.catalog

import com.sdrpro.model.Demod
import com.sdrpro.model.ModeGroup
import com.sdrpro.model.ModePreset

/**
 * 内置模式库。首版聚焦国内最常听的场景，顺序即模式库里的展示顺序。
 * 注意 433.92 MHz 是 ISM 里使用最密集的一段：门铃、遥控、气象站、TPMS、抄表都在这里。
 */
object ModeCatalog {

    val all: List<ModePreset> = listOf(
        // ---- 433 / 315 ISM ----
        ModePreset("ism433.doorbell", "433 门铃", ModeGroup.ISM, 433_920_000L, 200_000, Demod.OOK, "ev1527", 25_000, 1_024_000, hint = "EV1527 / PT2262 编码"),
        ModePreset("ism433.garage", "车库门 / 卷帘", ModeGroup.ISM, 433_920_000L, 200_000, Demod.OOK, "pt2262", 25_000, 1_024_000),
        ModePreset("ism433.remote", "通用遥控", ModeGroup.ISM, 433_920_000L, 400_000, Demod.OOK, null, 25_000, 1_024_000, hint = "先看波形再定编码"),
        ModePreset("ism433.weather", "无线气象站", ModeGroup.ISM, 433_920_000L, 200_000, Demod.FSK, "weather433", 25_000, 1_024_000, hint = "温湿度 / 风速雨量"),
        ModePreset("ism433.tpms", "胎压 TPMS", ModeGroup.ISM, 433_920_000L, 400_000, Demod.FSK, "tpms", 25_000, 1_024_000),
        ModePreset("ism433.meter", "无线抄表", ModeGroup.ISM, 433_920_000L, 200_000, Demod.FSK, "meter433", 25_000, 1_024_000, hint = "水电气表读数"),
        ModePreset("ism433.alarm", "电动车 / 防盗报警", ModeGroup.ISM, 433_920_000L, 400_000, Demod.OOK, null, 25_000, 1_024_000),
        ModePreset("ism433.smart", "智能家居 433", ModeGroup.ISM, 433_420_000L, 200_000, Demod.OOK, null, 25_000, 1_024_000),
        ModePreset("ism315.remote", "315 遥控", ModeGroup.ISM, 315_000_000L, 200_000, Demod.OOK, "pt2262", 25_000, 1_024_000),
        ModePreset("ism868.meter", "868 抄表 / 传感器", ModeGroup.ISM, 868_950_000L, 200_000, Demod.FSK, "mbus", 25_000, 1_024_000),

        // ---- 对讲 ----
        ModePreset("walkie.409", "409 公众对讲", ModeGroup.WALKIE, 409_750_000L, 12_500, Demod.NFM, null, 12_500, 1_024_000, hint = "20 个公众频道"),
        ModePreset("walkie.pmr446", "PMR446", ModeGroup.WALKIE, 446_006_250L, 12_500, Demod.NFM, null, 6_250, 1_024_000),
        ModePreset("walkie.frs", "FRS / GMRS", ModeGroup.WALKIE, 462_562_500L, 12_500, Demod.NFM, null, 12_500, 1_024_000),
        ModePreset("walkie.dmr", "DMR 数字对讲", ModeGroup.WALKIE, 438_500_000L, 12_500, Demod.FSK, "dmr", 12_500, 2_400_000),
        ModePreset("walkie.p25", "P25", ModeGroup.WALKIE, 155_400_000L, 12_500, Demod.FSK, "p25", 12_500, 2_400_000),
        ModePreset("walkie.tetra", "TETRA", ModeGroup.WALKIE, 412_300_000L, 25_000, Demod.PSK, "tetra", 25_000, 2_400_000),

        // ---- 航空 ----
        ModePreset("air.vhf", "空管 VHF", ModeGroup.AVIATION, 118_000_000L, 8_333, Demod.AM, "airband", 8_333, 2_400_000, hint = "118–136.975，全信道扫描"),
        ModePreset("air.uhf", "空管 UHF", ModeGroup.AVIATION, 225_000_000L, 25_000, Demod.AM, "airband", 25_000, 2_400_000),
        ModePreset("air.adsb", "ADS-B 1090", ModeGroup.AVIATION, 1_090_000_000L, 2_400_000, Demod.IQ, "adsb1090", 1_000_000, 2_400_000, hint = "航图 / 航班列表"),
        ModePreset("air.acars", "ACARS", ModeGroup.AVIATION, 131_550_000L, 25_000, Demod.AM, "acars", 25_000, 1_024_000),
        ModePreset("air.vdl2", "VDL Mode 2", ModeGroup.AVIATION, 136_975_000L, 25_000, Demod.PSK, "vdl2", 25_000, 2_400_000),

        // ---- 海事 ----
        ModePreset("sea.ais", "AIS 船舶", ModeGroup.MARINE, 161_975_000L, 25_000, Demod.FSK, "ais", 25_000, 1_024_000, hint = "161.975 / 162.025 双信道"),
        ModePreset("sea.vhf16", "VHF 16 遇险", ModeGroup.MARINE, 156_800_000L, 16_000, Demod.NFM, null, 25_000, 1_024_000),

        // ---- 业余 ----
        ModePreset("ham.2m", "2m 中继", ModeGroup.AMATEUR, 145_500_000L, 12_500, Demod.NFM, "ctcss", 12_500, 1_024_000),
        ModePreset("ham.70cm", "70cm 中继", ModeGroup.AMATEUR, 438_500_000L, 12_500, Demod.NFM, "ctcss", 12_500, 1_024_000),
        ModePreset("ham.hf", "HF 单边带", ModeGroup.AMATEUR, 7_074_000L, 2_700, Demod.USB, null, 1_000, 512_000),
        ModePreset("ham.aprs", "APRS", ModeGroup.AMATEUR, 144_800_000L, 12_500, Demod.NFM, "aprs", 12_500, 1_024_000),

        // ---- 广播 ----
        ModePreset("bc.fm", "FM 广播", ModeGroup.BROADCAST, 98_000_000L, 200_000, Demod.WFM, "rds", 100_000, 1_024_000),
        ModePreset("bc.am", "AM 中波", ModeGroup.BROADCAST, 1_000_000L, 9_000, Demod.AM, null, 9_000, 256_000),
        ModePreset("bc.sw", "短波广播", ModeGroup.BROADCAST, 9_600_000L, 9_000, Demod.AM, null, 5_000, 512_000),

        // ---- 寻呼 / 物联网 ----
        ModePreset("pager.pocsag", "POCSAG 寻呼", ModeGroup.PAGER, 152_650_000L, 12_500, Demod.FSK, "pocsag", 12_500, 1_024_000),
        ModePreset("pager.flex", "FLEX 寻呼", ModeGroup.PAGER, 929_000_000L, 25_000, Demod.FSK, "flex", 25_000, 1_024_000),
        ModePreset("iot.lora", "LoRa / Meshtastic", ModeGroup.IOT, 470_300_000L, 500_000, Demod.IQ, "lora", 100_000, 2_400_000),

        // ---- 卫星 / 气象 ----
        ModePreset("sat.noaa", "NOAA APT", ModeGroup.SAT, 137_100_000L, 40_000, Demod.WFM, "apt", 5_000, 1_024_000),
        ModePreset("sat.meteor", "Meteor LRPT", ModeGroup.SAT, 137_900_000L, 120_000, Demod.PSK, "lrpt", 5_000, 1_024_000),
        ModePreset("sat.sonde", "气象球探空仪", ModeGroup.SAT, 402_500_000L, 20_000, Demod.FSK, "sonde", 5_000, 1_024_000),
    )

    fun byGroup(): Map<ModeGroup, List<ModePreset>> =
        ModeGroup.entries.associateWith { g -> all.filter { it.group == g } }.filterValues { it.isNotEmpty() }

    fun byId(id: String): ModePreset? = all.firstOrNull { it.id == id }
}
