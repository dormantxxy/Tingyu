package com.lin.xmly.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.lin.xmly.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.ExpandMore

/**
 * 关于页（2026-12-26 lin 要求仿 bdFun 关于页）：
 * 大图标 + 版本居中，下接开发者 / 版本信息 / 关于分组卡片。
 * 开发者「做良好市民」（头像点击跳酷安主页）、协作者奶蛙；
 * 项目地址为公开 GitHub 仓库，点击跳转。
 * 检查更新、帮助与反馈、引用致谢均为可点行（展开或回调），
 * 不放点了没反应的假入口。
 */
@Composable
fun AboutScreen(
    versionName: String,
    versionCode: Long = 0,
    packageName: String = "com.lin.xmly",
    updatedAtText: String = "",
    onCheckUpdate: (() -> Unit)? = null,
    onOpenFeedback: (() -> Unit)? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var showCredits by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, CircleShape)
                    .pressClickable(scale = 0.92f, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MiuixIcons.Regular.Back, "返回", tint = XmlyColors.TextPrimary,
                    modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("关于", style = XmlyType.Display, color = XmlyColors.TextPrimary)

        // 大图标 + 版本（bdFun 式居中展示，图标为听屿播放音柱矢量重绘，
        // 不依赖位图放大，任意尺寸不糊；只留图标本体，无轨道环）
        Spacer(Modifier.height(36.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AboutAppIcon()
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "听屿",
            style = XmlyType.Title, color = XmlyColors.TextPrimary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "v$versionName",
            style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "一个简洁的音频播放器",
            style = XmlyType.Meta, color = XmlyColors.TextTertiary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(40.dp))

        // 开发者
        AboutSection("开发者")
        Spacer(Modifier.height(12.dp))
        AboutCard {
            DeveloperRow()
            AboutDivider()
            NaiwaRow()
        }
        Spacer(Modifier.height(28.dp))

        // 版本信息
        AboutSection("版本信息")
        Spacer(Modifier.height(12.dp))
        AboutCard {
            AboutValueRow("版本", versionName.ifBlank { "—" })
            AboutDivider()
            AboutValueRow("构建", if (versionCode > 0) versionCode.toString() else "—")
            if (updatedAtText.isNotBlank()) {
                AboutDivider()
                AboutValueRow("更新时间", updatedAtText)
            }
            AboutDivider()
            AboutValueRow("包名", packageName)
            if (onCheckUpdate != null) {
                AboutDivider()
                AboutLinkRow("检查更新", "手动检查服务器新版") { onCheckUpdate() }
            }
        }
        Spacer(Modifier.height(28.dp))

        // 关于
        AboutSection("关于")
        Spacer(Modifier.height(12.dp))
        AboutCard {
            AboutLinkRow(
                "软件介绍",
                if (showIntro) "收起" else "听屿是什么",
                expanded = showIntro,
            ) { showIntro = !showIntro }
            if (showIntro) {
                AboutDivider()
                Text(
                    "听屿是第三方喜马拉雅客户端，HyperOS 风格 + Miuix 玻璃模糊，" +
                        "主打轻量简洁：真推荐流与分类、搜索、订阅、云端历史与断点、" +
                        "离线缓存、评论、播放列表、后台播放与小米超级岛。" +
                        "登录后只播放账号本身有权听的内容。",
                    style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
                    lineHeight = 22.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            AboutDivider()
            if (onOpenFeedback != null) {
                AboutLinkRow("帮助与反馈", "提交 Bug、查看我的反馈处理进度") { onOpenFeedback() }
            } else {
                AboutValueRow("帮助与反馈", "设置页")
            }
            AboutDivider()
            AboutLinkRow(
                "引用",
                if (showCredits) "收起" else "开源组件与致谢",
                expanded = showCredits,
            ) { showCredits = !showCredits }
            if (showCredits) {
                AboutDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    listOf(
                        "Miuix" to "HyperOS 风格 Compose 组件库与玻璃模糊",
                        "Media3 / ExoPlayer" to "播放引擎与媒体会话（超级岛）",
                        "bdFun" to "界面形态参考（第三方 B 站客户端）",
                        "XMPro / XMPlus" to "接口方式参考，代码自写",
                    ).forEachIndexed { index, (name, desc) ->
                        if (index > 0) Spacer(Modifier.height(10.dp))
                        Text(name, style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary)
                        Text(desc, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                    }
                }
            }
            AboutDivider()
            AboutLinkRow("项目地址", "github.com/xxhh445/Tingyu") {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/xxhh445/Tingyu"))
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))

        Text(
            "本软件仅用于个人学习测试，与喜马拉雅官方无隶属或授权关系；" +
                "不绕过付费权限，只播放账号本身有权听的内容。",
            style = XmlyType.Meta, color = XmlyColors.TextTertiary, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(bottomInset))
    }
}

/** 听屿大图标：红橙渐变圆角底 + 白色播放三角与音柱，只留图标本体。 */
@Composable
private fun AboutAppIcon() {
    Box(
        Modifier.size(132.dp)
            .shadow(24.dp, RoundedCornerShape(34.dp), clip = false,
                ambientColor = XmlyColors.Accent.copy(alpha = 0.30f),
                spotColor = XmlyColors.Accent.copy(alpha = 0.40f))
            .clip(RoundedCornerShape(34.dp))
            .background(Brush.linearGradient(
                listOf(Color(0xFFFF8A5C), Color(0xFFF45A2A), Color(0xFFE04A1E))))
            .border(0.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(34.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(132.dp)) {
            val w = size.width; val h = size.height
            // 播放三角（圆角感靠短边收分）
            val tri = Path().apply {
                moveTo(w * 0.30f, h * 0.32f)
                lineTo(w * 0.30f, h * 0.68f)
                lineTo(w * 0.58f, h * 0.50f)
                close()
            }
            drawPath(tri, Color.White)
            // 音柱三根，高度错落
            val bars = listOf(0.66f to 0.38f, 0.75f to 0.30f, 0.84f to 0.42f)
            bars.forEach { (x, top) ->
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(w * x, h * top),
                    size = Size(w * 0.055f, h * (1f - top * 2f)),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                )
            }
        }
    }
}

@Composable
private fun AboutSection(title: String) {
    Text(title, style = XmlyType.Meta, color = XmlyColors.TextSecondary,
        fontWeight = FontWeight.Medium)
}

@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                ambientColor = XmlyColors.Shadow.copy(alpha = 0.06f),
                spotColor = XmlyColors.Shadow.copy(alpha = 0.09f))
            .clip(RoundedCornerShape(XmlyRadius.Card)).background(XmlyColors.Card)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
    ) { content() }
}

@Composable
private fun AboutDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp)
        .background(XmlyColors.Divider))
}

@Composable
private fun DeveloperRow() {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth()
            .pressClickable(scale = 0.99f) {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://www.coolapk.com/u/37463212"))
                    )
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.developer_avatar),
            contentDescription = "做良好市民头像",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(46.dp).clip(CircleShape)
                .border(0.5.dp, XmlyColors.CardBorder, CircleShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("做良好市民", style = XmlyType.Body, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text("开发者 · 酷安主页", style = XmlyType.Meta,
                color = XmlyColors.TextSecondary)
        }
        Icon(MiuixIcons.Regular.ChevronForward, contentDescription = null,
            tint = XmlyColors.TextTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun NaiwaRow() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.naiwa_avatar),
            contentDescription = "奶蛙头像",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(46.dp).clip(CircleShape)
                .border(0.5.dp, XmlyColors.CardBorder, CircleShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("奶蛙", style = XmlyType.Body, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text("开发协作者", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
        }
    }
}

@Composable
private fun AboutValueRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
            color = XmlyColors.TextPrimary)
        Spacer(Modifier.width(16.dp))
        Text(value, style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    expanded: Boolean? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .pressClickable(scale = 0.99f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
            color = XmlyColors.TextPrimary, modifier = Modifier.weight(1f))
        Text(subtitle, style = XmlyType.Meta, color = XmlyColors.TextTertiary)
        Spacer(Modifier.width(6.dp))
        Icon(
            if (expanded == true) MiuixIcons.Regular.ExpandMore
            else MiuixIcons.Regular.ChevronForward,
            contentDescription = null, tint = XmlyColors.TextTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}
