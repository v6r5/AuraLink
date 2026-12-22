package dev.auralink.ui.tokens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设计令牌唯一来源（docs/UI-DESIGN.md §3）。
 *
 * 规则：界面代码只引用这里的令牌，禁止散落写死色值 / 字号 / 间距 / 圆角。
 * 新增语义色先改文档 §3 再改这里，两边必须一致。
 */
object WbColor {

    /** 浅色语义色（默认跟随系统浅色）。 */
    object Light {
        val brand = Color(0xFF1F4FD8)
        val brandSoft = Color(0xFFDCE4FF)
        val bg = Color(0xFFF8F9FC)
        val surface = Color(0xFFFFFFFF)
        val surfaceAlt = Color(0xFFF1F3F8)
        val border = Color(0xFFE3E7EF)
        val text = Color(0xFF191C20)
        val textSub = Color(0xFF44474F)
        val textFaint = Color(0xFF8A8F99)
        val success = Color(0xFF1A7F4B)
        val warning = Color(0xFFB26B00)
        val danger = Color(0xFFB3261E)
        val info = Color(0xFF0F6E8C)

        // Material 语义位的派生值（不新增业务含义，只做映射）
        val onBrand = Color(0xFFFFFFFF)
        val onBrandContainer = Color(0xFF00174A)
        val errorContainer = Color(0xFFFFDAD6)
        val onErrorContainer = Color(0xFF410002)
    }

    /** 深色语义色（不用纯黑，三层灰 #0E1014 → #171A20 → #1F232B）。 */
    object Dark {
        val brand = Color(0xFFB4C5FF)
        val brandSoft = Color(0xFF143FA8)
        val bg = Color(0xFF0E1014)
        val surface = Color(0xFF171A20)
        val surfaceAlt = Color(0xFF1F232B)
        val border = Color(0xFF2A2F39)
        val text = Color(0xFFE2E2E6)
        val textSub = Color(0xFFC4C6D0)
        val textFaint = Color(0xFF7C828D)
        val success = Color(0xFF4FD08A)
        val warning = Color(0xFFF0B429)
        val danger = Color(0xFFF2B8B5)
        val info = Color(0xFF5BC8E8)

        val onBrand = Color(0xFF002D7A)
        val onBrandContainer = Color(0xFFDCE4FF)
        val errorContainer = Color(0xFF8C1D18)
        val onErrorContainer = Color(0xFFFFDAD6)
    }

    /** 高对比：白底黑字，无障碍优先。 */
    object HighContrast {
        val brand = Color(0xFF0033CC)
        val brandSoft = Color(0xFFD6E0FF)
        val bg = Color(0xFFFFFFFF)
        val surface = Color(0xFFFFFFFF)
        val surfaceAlt = Color(0xFFF2F2F2)
        val border = Color(0xFF000000)
        val text = Color(0xFF000000)
        val textSub = Color(0xFF1A1A1A)
        val textFaint = Color(0xFF4D4D4D)
        val success = Color(0xFF00662E)
        val warning = Color(0xFF7A4A00)
        val danger = Color(0xFFB00020)
        val info = Color(0xFF004C66)
        val onBrand = Color(0xFFFFFFFF)
        val onBrandContainer = Color(0xFF000000)
        val errorContainer = Color(0xFFFFDAD6)
        val onErrorContainer = Color(0xFF410002)
    }

    /** 品牌：indigo 品牌化浅色。 */
    object Brand {
        val brand = Color(0xFF1F4FD8)
        val brandSoft = Color(0xFFDCE4FF)
        val bg = Color(0xFFEEF2FF)
        val surface = Color(0xFFFFFFFF)
        val surfaceAlt = Color(0xFFE3E9FF)
        val border = Color(0xFFC9D4F5)
        val text = Color(0xFF0F1730)
        val textSub = Color(0xFF33406B)
        val textFaint = Color(0xFF6B7699)
        val success = Color(0xFF1A7F4B)
        val warning = Color(0xFF9A5B00)
        val danger = Color(0xFFB3261E)
        val info = Color(0xFF0F6E8C)
        val onBrand = Color(0xFFFFFFFF)
        val onBrandContainer = Color(0xFF00174A)
        val errorContainer = Color(0xFFFFDAD6)
        val onErrorContainer = Color(0xFF410002)
    }

    /** 纸质：暖纸护眼。 */
    object Paper {
        val brand = Color(0xFF8A5A2B)
        val brandSoft = Color(0xFFEADBC4)
        val bg = Color(0xFFF5EFE6)
        val surface = Color(0xFFFBF7F0)
        val surfaceAlt = Color(0xFFEDE4D6)
        val border = Color(0xFFD9CCB8)
        val text = Color(0xFF2B2417)
        val textSub = Color(0xFF4A3F30)
        val textFaint = Color(0xFF6E6353)
        val success = Color(0xFF3F6B2A)
        val warning = Color(0xFF8A5A00)
        val danger = Color(0xFF9C2B20)
        val info = Color(0xFF2F5F73)
        val onBrand = Color(0xFFFFFFFF)
        val onBrandContainer = Color(0xFF2B1C0B)
        val errorContainer = Color(0xFFF3DAD5)
        val onErrorContainer = Color(0xFF3A0B06)
    }
}

/**
 * 6 种情绪环色（两模式共用，语义固定；docs/UI-DESIGN.md §3.2）。
 * 与宿主 `/emotion` 端点的 mood 取值一一对应，由 data/EmotionPalette.kt 再做一次映射。
 */
object WbEmotion {
    val calm = Color(0xFF3B82C4)     // 平静：一切正常
    val focus = Color(0xFF1A7F4B)    // 专注：正在处理
    val content = Color(0xFF2E9E6B)  // 满足：刚完成
    val anxious = Color(0xFFD08A19)  // 焦虑：有阻塞
    val tired = Color(0xFF8A8F99)    // 疲惫：连续运行过久
    val curious = Color(0xFF4C6FE0)  // 好奇：出现新任务
}

/** 字号层级（360dp 宽基准；docs/UI-DESIGN.md §3.3）。 */
object WbType {
    val display = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
    val title = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    val label = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val meta = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal)

    /** 数字用等宽、tabular，避免进度数字跳动。 */
    val mono = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

/** 间距阶梯（8pt 基线；docs/UI-DESIGN.md §3.4）。 */
object WbSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp

    /** 页面左右边距。 */
    val page = 16.dp
}

/** 圆角（docs/UI-DESIGN.md §3.4）。 */
object WbRadius {
    val card = 12.dp
    val section = 16.dp
    val pill = 999.dp
}

/** 触控底线（README §6.4 硬要求）。 */
object WbTouch {
    val min = 44.dp
}