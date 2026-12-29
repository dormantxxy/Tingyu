package com.lin.xmly.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * HyperOS 风格设计 token（v2 打磨版）。
 *
 * 原则：浅冷灰底 + 纯白卡片 + 发丝描边 + 极柔阴影，橙色只做点缀；
 * 玻璃 = miuix-blur 真 backdrop（浮动层透出滚动内容并模糊）+ 白色
 * 混色提亮 + BloomStroke 高光描边，不再是半透明白假玻璃。
 * 圆角/间距/字阶全走下面这套刻度，不随手写数值。
 */
/**
 * 颜色 token 随深色模式切换：dark 是 Compose state，界面读 token 时
 * 自动订阅，切换模式整屏重组。深色走 HyperOS 式深灰底 + 提亮卡片，
 * 玻璃混色从白转深灰，橙色点缀不变。
 */
object XmlyColors {
    var dark by mutableStateOf(false)

    val Bg get() = if (dark) Color(0xFF101114) else Color(0xFFF2F3F6)
    val Card get() = if (dark) Color(0xFF1D1F24) else Color.White
    val TextPrimary get() = if (dark) Color(0xFFF2F3F6) else Color(0xFF191B1F)
    val TextSecondary get() = if (dark) Color(0xFFA6ABB5) else Color(0xFF7A7E87)
    val TextTertiary get() = if (dark) Color(0xFF6E737E) else Color(0xFFA6ABB5)
    val Accent = Color(0xFFF45A2A)
    val AccentDeep get() = if (dark) Color(0xFFFF7A4D) else Color(0xFFE04A1E)
    val AccentSoft get() = if (dark) Color(0xFF3A231B) else Color(0xFFFFEAE2)
    val ChipBg get() = if (dark) Color(0xFF2A2C32) else Color(0xFFE9EAEE)
    val Divider get() = if (dark) Color(0x14FFFFFF) else Color(0x0A000000)
    val CardBorder get() = if (dark) Color(0x1AFFFFFF) else Color(0x0D000000)

    /** 反色按钮（黑圆播放键）：浅色黑底白字，深色白底黑字。 */
    val InverseBg get() = TextPrimary
    val InverseFg get() = Bg

    /** 玻璃混色：叠在模糊 backdrop 上，alpha 决定通透度。 */
    val GlassTint get() = if (dark) Color(0xFF23252B).copy(alpha = 0.55f)
        else Color.White.copy(alpha = 0.52f)

    /** 无 backdrop 时的降级玻璃底（搜索框等内容层内元素）。 */
    val GlassFallback get() = if (dark) Color(0xFF23252B).copy(alpha = 0.82f)
        else Color.White.copy(alpha = 0.78f)
    val GlassBorder get() = if (dark) Color.White.copy(alpha = 0.16f)
        else Color.White.copy(alpha = 0.65f)

    /** 玻璃安全层：backdrop 捕获异常时兜底，浅色提亮、深色压暗。 */
    val GlassSafety get() = if (dark) Color(0xFF1D1F24).copy(alpha = 0.45f)
        else Color.White.copy(alpha = 0.45f)
    val Shadow get() = if (dark) Color.Black else Color(0xFF2A2E3A)
}

/**
 * 同心圆角：贴边嵌套时内圆角 = 外圆角 − 内边距 − 外描边，
 * 这样内外圆弧共圆心、拐角斜对角与直边等宽；算到 8dp 锁住保底，
 * 不把内层算成直角。留白 ≥32dp 时内外视觉脱钩，内层按自身
 * 组件刻度恢复圆润（[decoupled]），不再跟随公式缩小。
 */
fun concentricRadius(
    outer: androidx.compose.ui.unit.Dp,
    inset: androidx.compose.ui.unit.Dp,
    border: androidx.compose.ui.unit.Dp = 0.dp,
    decoupled: androidx.compose.ui.unit.Dp? = null,
): androidx.compose.ui.unit.Dp =
    if (inset >= 32.dp && decoupled != null) decoupled
    else maxOf(8.dp, outer - inset - border)

/**
 * 圆角刻度：卡片 24 / 行卡 22 / 药丸全圆。
 * CoverSmall 是行卡内贴边封面：行卡 22 − 内边距 12 − 描边 0.5
 * ≈ 9.5，取 10dp 同心值（旧 14dp 内圆角偏大、拐角发紧）。
 * 独立大封面（专辑头图/播放页/历史墙）不贴外框，按自身尺寸取。
 */
object XmlyRadius {
    val Card = 24.dp
    val Row = 22.dp
    val CoverSmall = 10.dp
    val CoverMedium = 20.dp
    val CoverLarge = 32.dp
    val Glass = 30.dp

    /** 精选大卡（28）内距边 12dp 的玻璃信息条：28 − 12 = 16。 */
    val HeroGlass = concentricRadius(28.dp, 12.dp)

    /** 继续收听卡（24）内距边 14dp、描边 0.5 的封面：同心值 9.5。 */
    val ContinueCover = concentricRadius(Card, 14.dp, 0.5.dp)

    /** 卡片（24）内距边 16–20dp 的输入框：公式值 ≤8，锁 8dp 保底。 */
    val NestedInput = concentricRadius(Card, 16.dp, 0.5.dp)

    /** 迷你播放器玻璃（30）内距左 10 / 上 8 的封面：同心值约 20，
     *  46dp 封面取 16dp 在同心与封面自身方正感之间折中（旧 13 偏方）。 */
    val MiniCover = 16.dp
}

/** 间距刻度：页面边距 20，卡片内边距 16，元素间距走 4 的倍数。 */
object XmlySpace {
    val Page = 20.dp
    val CardPadding = 16.dp
    val GapSmall = 8.dp
    val Gap = 12.dp
    val GapLarge = 16.dp
    val Section = 24.dp
}

/** 字阶：大标题收紧字距，正文行高 1.45，元信息降一档灰。 */
object XmlyType {
    val Display = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    val Title = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, lineHeight = 27.sp)
    val Section = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp)
    val Body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val BodyRegular = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
    val Meta = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp)
    val Caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
fun XmlyTheme(dark: Boolean = XmlyColors.dark, content: @Composable () -> Unit) {
    XmlyColors.dark = dark
    MiuixTheme(
        colors = if (dark) darkColorScheme(
            primary = XmlyColors.Accent,
            onPrimary = Color.White,
            background = XmlyColors.Bg,
            onBackground = XmlyColors.TextPrimary,
            onBackgroundVariant = XmlyColors.TextSecondary,
            surface = XmlyColors.Card,
            onSurface = XmlyColors.TextPrimary,
            surfaceContainer = XmlyColors.ChipBg,
            onSurfaceContainer = XmlyColors.TextPrimary,
        ) else lightColorScheme(
            primary = XmlyColors.Accent,
            onPrimary = Color.White,
            background = XmlyColors.Bg,
            onBackground = XmlyColors.TextPrimary,
            onBackgroundVariant = XmlyColors.TextSecondary,
            surface = XmlyColors.Card,
            onSurface = XmlyColors.TextPrimary,
            surfaceContainer = Color(0xFFE9EAEE),
            onSurfaceContainer = XmlyColors.TextPrimary,
        ),
        content = content,
    )
}

fun formatCount(n: Long): String = when {
    n >= 100_000_000 -> "%.1f亿".format(n / 100_000_000.0)
    n >= 10_000 -> "%.1f万".format(n / 10_000.0)
    else -> n.toString()
}

fun formatDuration(sec: Int): String {
    if (sec <= 0) return "--:--"
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatMs(ms: Long): String = if (ms <= 0) "00:00" else formatDuration((ms / 1000).toInt())

/**
 * VIP 剩余时间文案（我的页账号卡）：expireTime 来自 currentUser 的
 * vipExpireTime，单位未注明——小于 1e11 按秒、否则按毫秒归一。
 * isVip 是服务端当前权益的权威标记：isVip=true 时到期字段若已过期
 * 或不合理（旧 VIP 到期日残留、畅听卡/免费时长权益不走这个字段），
 * 返回 null 走「畅听全站」兜底，绝不显示自相矛盾的「VIP 已过期」
 * （2026-12-29 lin 真机报误报）。0/负数/明显不合理同样返回 null。
 */
fun vipRemainingText(
    expireTime: Long,
    nowMs: Long = System.currentTimeMillis(),
    isVip: Boolean = true,
): String? {
    if (expireTime <= 0) return null
    val expireMs = if (expireTime < 100_000_000_000L) expireTime * 1000 else expireTime
    // 合理性：2015 年前或 20 年后都不是真到期时间（可能是天数/其他字段）
    if (expireMs < 1_420_070_400_000L || expireMs > nowMs + 20L * 365 * 24 * 3600_000) return null
    val diff = expireMs - nowMs
    if (diff <= 0) return if (isVip) null else "VIP 已过期"
    val hour = 3_600_000L
    val day = 24 * hour
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
        .format(java.util.Date(expireMs))
    return when {
        diff < hour -> "剩余不到 1 小时 · $date 到期"
        diff < day -> "剩余 ${diff / hour} 小时 · $date 到期"
        else -> "剩余 ${diff / day} 天 · $date 到期"
    }
}
