package com.sdrpro.model

enum class Form(val label: String) {
    PORTRAIT_PHONE("竖屏手机"),
    LANDSCAPE_PHONE("横屏手机"),
    TABLET("平板 / 折叠展开"),
}

/**
 * 布局规格。界面按这个取值排版，不写死"手机就是竖的"。
 */
data class LayoutSpec(
    val form: Form,
    val spectrumWeight: Float,
    val waterfallWeight: Float,
    val sideRailWidthDp: Int,
    val drawerFraction: Float,
    val tabsPlacement: String,
    val floatTabBar: Boolean,
)

object Layouts {

    fun forSize(widthDp: Int, heightDp: Int): LayoutSpec {
        val landscape = widthDp > heightDp
        val tablet = minOf(widthDp, heightDp) >= 600
        return when {
            tablet && landscape -> LayoutSpec(
                form = Form.TABLET,
                spectrumWeight = 1.0f,
                waterfallWeight = 1.4f,
                sideRailWidthDp = 84,
                drawerFraction = 0.34f,
                tabsPlacement = "左侧竖排",
                floatTabBar = false,
            )
            tablet -> LayoutSpec(
                form = Form.TABLET,
                spectrumWeight = 1.0f,
                waterfallWeight = 1.2f,
                sideRailWidthDp = 84,
                drawerFraction = 0.32f,
                tabsPlacement = "左侧竖排",
                floatTabBar = false,
            )
            landscape -> LayoutSpec(
                form = Form.LANDSCAPE_PHONE,
                spectrumWeight = 1.0f,
                waterfallWeight = 1.1f,
                sideRailWidthDp = 64,
                drawerFraction = 0.38f,
                tabsPlacement = "左侧竖排",
                floatTabBar = true,
            )
            else -> LayoutSpec(
                form = Form.PORTRAIT_PHONE,
                spectrumWeight = 1.0f,
                waterfallWeight = 1.0f,
                sideRailWidthDp = 0,
                drawerFraction = 0.45f,
                tabsPlacement = "底部悬浮",
                floatTabBar = true,
            )
        }
    }
}
