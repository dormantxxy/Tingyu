package com.lin.xmly.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.anim.DecelerateEasing
import top.yukonga.miuix.kmp.anim.SinOutEasing
import top.yukonga.miuix.kmp.anim.folmeSpring

/**
 * 听屿动效口径（2026-12-26，lin 要求加动画并查 Miuix 现成组件）。
 *
 * Miuix 0.9.4 自带动画家当（查 miuix-ui.aar 实测）：
 * - `top.yukonga.miuix.kmp.anim.folmeSpring(damping, response)`：HyperOS
 *   Folme 物理弹簧，damping=阻尼比（1=临界无过冲、<1 微弹），
 *   response=响应秒数（越小越快）；内部 stiffness=(2π/response)²。
 * - `SinOutEasing`（sin(t·π/2)）、`DecelerateEasing`、`AccelerateEasing`。
 * - 组件内建动画：FloatingNavigationBar/NavigationBar、TabRow、
 *   PullToRefresh、BottomSheet、Overscroll（utils.MiuixOverscrollEffect）、
 *   MiuixIndication 按压遮罩——底栏是自绘玻璃条（要真 backdrop 模糊），
 *   换官方 NavigationBar 会丢玻璃，故保留自绘、只借 folmeSpring 手感。
 * 页面转场/入场 Miuix 没有现成容器，用 Compose AnimatedContent +
 * 上面的 folmeSpring/SinOutEasing 拼，参数按 HyperOS 导航口径：
 * push folme(0.96, 0.34)、pop folme(0.98, 0.30)。
 */
object XmlyMotion {
    /** 页面推入（专辑详情等二级页）。 */
    fun <T> push(): SpringSpec<T> = folmeSpring(damping = 0.96f, response = 0.34f)

    /** 页面返回。 */
    fun <T> pop(): SpringSpec<T> = folmeSpring(damping = 0.98f, response = 0.30f)

    /** 播放器展开/收起：略带过冲，像从迷你条里长出来。 */
    fun <T> playerExpand(): SpringSpec<T> = folmeSpring(damping = 0.92f, response = 0.42f)

    /** 底栏选中胶囊滑动 / 图标缩放。 */
    fun <T> tab(): SpringSpec<T> = folmeSpring(damping = 0.86f, response = 0.38f)

    /** 卡片错峰入场：轻微过冲的落位。 */
    fun <T> entrance(): SpringSpec<T> = folmeSpring(damping = 0.90f, response = 0.46f)

    /** 按压回弹（替代旧 spring(0.55, 520)，手感更 Folme）。 */
    fun <T> press(): SpringSpec<T> = folmeSpring(damping = 0.80f, response = 0.30f)

    /** 淡入淡出：SinOut 前快后慢，HyperOS 遮罩/内容同款曲线。 */
    fun <T> fadeInSpec(durationMs: Int = 240): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMs, easing = SinOutEasing)

    fun <T> fadeOutSpec(durationMs: Int = 180): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMs, easing = DecelerateEasing())
}

/** 系统关了动画（开发者选项动画缩放=0）时全部瞬时完成，不跟系统对着干。 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
        }.getOrDefault(true)
    }
}

enum class RouteMotion { TabForward, TabBack, Push, Pop, PlayerExpand, PlayerCollapse, Fade }

/**
 * 页面转场容器：AnimatedContent 按 [motion] 决定方向。
 * - Tab：横向轻移 6% 宽 + 淡入淡出（方向随 tab 增减）
 * - Push/Pop：新页从右 14% 推入、旧页左移 6% 退后（HyperOS 导航式），返回反向
 * - PlayerExpand/Collapse：整页从底升起/落回 + 轻缩放，呼应迷你播放器位置
 * 内容层在 layerBackdrop 捕获内，转场中两页同绘，玻璃底栏采样照常。
 */
@Composable
fun <T> RouteTransition(
    targetState: T,
    motion: RouteMotion,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val motionEnabled = rememberMotionEnabled()
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (!motionEnabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else when (motion) {
                RouteMotion.TabForward -> (
                    slideInHorizontally(XmlyMotion.push()) { it / 16 } +
                        fadeIn(XmlyMotion.fadeInSpec())
                    ) togetherWith (
                    slideOutHorizontally(XmlyMotion.pop()) { -it / 24 } +
                        fadeOut(XmlyMotion.fadeOutSpec())
                    )
                RouteMotion.TabBack -> (
                    slideInHorizontally(XmlyMotion.push()) { -it / 16 } +
                        fadeIn(XmlyMotion.fadeInSpec())
                    ) togetherWith (
                    slideOutHorizontally(XmlyMotion.pop()) { it / 24 } +
                        fadeOut(XmlyMotion.fadeOutSpec())
                    )
                RouteMotion.Push -> (
                    slideInHorizontally(XmlyMotion.push()) { it * 14 / 100 } +
                        fadeIn(XmlyMotion.fadeInSpec(200))
                    ) togetherWith (
                    slideOutHorizontally(XmlyMotion.pop()) { -it * 6 / 100 } +
                        scaleOut(XmlyMotion.pop(), targetScale = 0.985f) +
                        fadeOut(XmlyMotion.fadeOutSpec(200))
                    )
                RouteMotion.Pop -> (
                    slideInHorizontally(XmlyMotion.pop()) { -it * 6 / 100 } +
                        scaleIn(XmlyMotion.pop(), initialScale = 0.985f) +
                        fadeIn(XmlyMotion.fadeInSpec(200))
                    ) togetherWith (
                    slideOutHorizontally(XmlyMotion.pop()) { it * 14 / 100 } +
                        fadeOut(XmlyMotion.fadeOutSpec(200))
                    )
                RouteMotion.PlayerExpand -> (
                    slideInVertically(XmlyMotion.playerExpand()) { it * 55 / 100 } +
                        scaleIn(XmlyMotion.playerExpand(), initialScale = 0.94f) +
                        fadeIn(XmlyMotion.fadeInSpec(220))
                    ) togetherWith (
                    scaleOut(XmlyMotion.pop(), targetScale = 0.97f) +
                        fadeOut(XmlyMotion.fadeOutSpec(220))
                    )
                RouteMotion.PlayerCollapse -> (
                    scaleIn(XmlyMotion.pop(), initialScale = 0.97f) +
                        fadeIn(XmlyMotion.fadeInSpec(220))
                    ) togetherWith (
                    slideOutVertically(XmlyMotion.playerExpand()) { it * 55 / 100 } +
                        scaleOut(XmlyMotion.playerExpand(), targetScale = 0.94f) +
                        fadeOut(XmlyMotion.fadeOutSpec(220))
                    )
                RouteMotion.Fade ->
                    fadeIn(XmlyMotion.fadeInSpec()) togetherWith
                        fadeOut(XmlyMotion.fadeOutSpec())
            }
        },
        label = "routeTransition",
    ) { state -> content(state) }
}

/**
 * 卡片错峰入场：淡入 + 上浮 18dp + 0.97→1 缩放，folmeSpring 落位。
 * [index] 只决定延迟（每张 +45ms，封顶 8 张），列表滚动复用时
 * remember(key) 保证同一条目不重复播；key 变（换频道/搜索结果）重播。
 */
// 已播过入场的条目（进程内）：列表滚动复用/回滚时不重复播，
// 只有新数据（新 key）才错峰入场。
private val entranceSeen = mutableSetOf<Any?>()

@Composable
fun Modifier.entrance(index: Int = 0, key: Any? = Unit): Modifier {
    val motionEnabled = rememberMotionEnabled()
    val alreadySeen = remember(key) { key in entranceSeen }
    val progress = remember(key) {
        Animatable(if (motionEnabled && !alreadySeen) 0f else 1f)
    }
    LaunchedEffect(key, motionEnabled) {
        if (!motionEnabled || alreadySeen) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (progress.value < 1f) {
            delay((index.coerceIn(0, 8) * 45).toLong())
            progress.animateTo(1f, XmlyMotion.entrance())
            entranceSeen += key
            if (entranceSeen.size > 600) entranceSeen.clear()
        }
    }
    val p = progress.value
    return this.graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 18f * density
        val s = 0.97f + 0.03f * p
        scaleX = s
        scaleY = s
    }
}
