package com.sdrpro.ui.theme

/** 设计令牌：与 web/src/tokens.ts 同源，改颜色只改这一处。 */
object Tokens {
    data class Palette(
        val bg0: Long, val bg1: Long, val bg2: Long,
        val glass: Long, val glass2: Long,
        val line: Long, val line2: Long,
        val text: Long, val dim: Long, val dimmer: Long,
        val pri: Long, val pri2: Long,
        val ok: Long, val warn: Long, val danger: Long,
        val spec: Long, val spec2: Long,
    )

    val Dark = Palette(
        bg0 = 0xFF06080E, bg1 = 0xFF0A0E1A, bg2 = 0xFF111A2E,
        glass = 0x11FFFFFF, glass2 = 0x1BFFFFFF,
        line = 0x1DFFFFFF, line2 = 0x38FFFFFF,
        text = 0xFFF2F5FB, dim = 0xFF98A5BA, dimmer = 0xFF63708A,
        pri = 0xFF7E9DFF, pri2 = 0xFFA78BFA,
        ok = 0xFF4ADE80, warn = 0xFFFBBF24, danger = 0xFFFB7185,
        spec = 0xFF8FC2FF, spec2 = 0xFFC0A6FF,
    )

    val Light = Palette(
        bg0 = 0xFFEDF1F9, bg1 = 0xFFF7F9FD, bg2 = 0xFFE3EAF7,
        glass = 0x85FFFFFF, glass2 = 0xBDFFFFFF,
        line = 0x1A101C34, line2 = 0x33101C34,
        text = 0xFF0E1524, dim = 0xFF525E76, dimmer = 0xFF7A8698,
        pri = 0xFF4C63F0, pri2 = 0xFF8B5CF6,
        ok = 0xFF12A150, warn = 0xFFC2740A, danger = 0xFFDC2749,
        spec = 0xFF2C63EF, spec2 = 0xFF7C3AED,
    )

    const val BLUR_GLASS_DP = 30
    const val RADIUS_TABBAR_DP = 32
    const val RADIUS_SHEET_DP = 26
    const val TABBAR_HEIGHT_DP = 64
}
