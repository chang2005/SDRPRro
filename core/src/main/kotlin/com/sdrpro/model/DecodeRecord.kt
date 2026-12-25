package com.sdrpro.model

/**
 * 所有解码器统一产出这一种记录，列表 / 详情 / 地图 / 导出 / 通知全部复用。
 */
data class DecodeRecord(
    val timeMs: Long,
    val freqHz: Long,
    val mode: String,
    val levelDb: Float,
    val confidence: Float,
    val key: String? = null,
    val fields: Map<String, String> = emptyMap(),
    val raw: ByteArray? = null,
) {
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim().lowercase()
        if (key?.lowercase()?.contains(q) == true) return true
        return fields.any { (k, v) -> k.lowercase().contains(q) || v.lowercase().contains(q) }
    }
}
