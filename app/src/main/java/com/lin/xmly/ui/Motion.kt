package com.lin.xmly.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.anim.DecelerateEasing
import top.yukonga.miuix.kmp.anim.SinOutEasing
import top.yukonga.miuix.kmp.anim.folmeSpring

/** 页面按固定时长交接，弹簧只用于局部直接操作。 */
object XmlyMotion {
    fun <T> playerExpand(): SpringSpec<T> = folmeSpring(damping = 0.96f, response = 0.32f)

    /** 底栏选中胶囊滑动 / 图标缩放。 */
    fun <T> tab(): SpringSpec<T> = folmeSpring(damping = 0.95f, response = 0.26f)

    /** 短提示入场。 */
    fun <T> entrance(): SpringSpec<T> = folmeSpring(damping = 0.97f, response = 0.30f)

    /** 按压回弹（替代旧 spring(0.55, 520)，手感更 Folme）。 */
    fun <T> press(): SpringSpec<T> = folmeSpring(damping = 0.92f, response = 0.22f)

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

// 只移动前景页，退出页尽早释放，避免两张整屏同时缩放、位移和混合。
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
                RouteMotion.TabForward, RouteMotion.TabBack -> {
                    val direction = if (motion == RouteMotion.TabForward) 1 else -1
                    (slideInHorizontally(XmlyMotion.fadeInSpec(190)) { direction * it / 24 } +
                        fadeIn(XmlyMotion.fadeInSpec(160))) togetherWith fadeOut(XmlyMotion.fadeOutSpec(100))
                }
                RouteMotion.Push ->
                    (slideInHorizontally(XmlyMotion.fadeInSpec(240)) { it / 8 } +
                        fadeIn(XmlyMotion.fadeInSpec(190))) togetherWith fadeOut(XmlyMotion.fadeOutSpec(140))
                RouteMotion.Pop ->
                    fadeIn(XmlyMotion.fadeInSpec(160)) togetherWith
                        (slideOutHorizontally(XmlyMotion.fadeOutSpec(200)) { it / 8 } +
                            fadeOut(XmlyMotion.fadeOutSpec(180)))
                RouteMotion.PlayerExpand ->
                    (slideInVertically(XmlyMotion.fadeInSpec(280)) { it / 4 } +
                        fadeIn(XmlyMotion.fadeInSpec(210))) togetherWith fadeOut(XmlyMotion.fadeOutSpec(150))
                RouteMotion.PlayerCollapse ->
                    fadeIn(XmlyMotion.fadeInSpec(190)) togetherWith
                        (slideOutVertically(XmlyMotion.fadeOutSpec(230)) { it / 4 } +
                            fadeOut(XmlyMotion.fadeOutSpec(210)))
                RouteMotion.Fade ->
                    fadeIn(XmlyMotion.fadeInSpec(160)) togetherWith fadeOut(XmlyMotion.fadeOutSpec(120))
            }
        },
        label = "routeTransition",
    ) { state -> content(state) }
}
