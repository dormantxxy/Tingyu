package com.lin.xmly.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.xmly.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

/**
 * 赞赏页（2026-12-26 lin 要求）：设置页入口进，展示 lin 的微信赞赏码。
 * 赞赏码原图整幅展示不裁切（裁掉静区/定位点会扫不出来），白卡承托，
 * 深色模式下也保持白底保扫码对比度；可保存到相册后在微信里扫图。
 */
@Composable
fun DonateScreen(
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding(),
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
            Spacer(Modifier.width(14.dp))
            Text("赞赏支持", style = XmlyType.Display, color = XmlyColors.TextPrimary)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "这是个人学习测试项目，觉得好用可以请开发者喝杯奶茶，完全自愿，不影响任何功能。",
            style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.height(24.dp))

        // 赞赏码白卡：外卡 24 圆角、内边距 16，内图圆角按同心公式锁 8 保底
        Column(
            Modifier.fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                    ambientColor = XmlyColors.Shadow.copy(alpha = 0.06f),
                    spotColor = XmlyColors.Shadow.copy(alpha = 0.09f))
                .clip(RoundedCornerShape(XmlyRadius.Card)).background(Color.White)
                .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.donate_code),
                contentDescription = "微信赞赏码",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth()
                    .aspectRatio(571f / 589f)
                    .clip(RoundedCornerShape(XmlyRadius.NestedInput)),
            )
            Spacer(Modifier.height(14.dp))
            Text("微信扫一扫，赞赏开发者", style = XmlyType.Body,
                color = Color(0xFF191B1F), textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text("做良好市民 · 开发者", style = XmlyType.Meta,
                color = Color(0xFF7A7E87), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))

        Box(
            Modifier.fillMaxWidth()
                .shadow(12.dp, CircleShape, clip = false,
                    ambientColor = XmlyColors.Accent.copy(alpha = 0.28f),
                    spotColor = XmlyColors.Accent.copy(alpha = 0.34f))
                .clip(CircleShape)
                .background(Brush.horizontalGradient(
                    listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
                .pressClickable(scale = 0.97f) {
                    if (!saving) {
                        saving = true
                        note = null
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                saveDonateCodeToGallery(context)
                            }
                            saving = false
                            note = if (ok) "已保存到相册，打开微信扫一扫选这张图即可"
                                else "保存失败，可以直接用另一台手机扫上面的码"
                        }
                    }
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (saving) "保存中…" else "保存赞赏码到相册", color = Color.White,
                style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold)
        }
        if (note != null) {
            Spacer(Modifier.height(12.dp))
            Text(note!!, style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(bottomInset))
    }
}

/** 赞赏码存相册（MediaStore，minSdk 33 无需存储权限）；PNG 无损保扫码。 */
private fun saveDonateCodeToGallery(context: android.content.Context): Boolean =
    runCatching {
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.donate_code)
            ?: return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "tingyu-donate-code.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/喜马拉雅")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        val written = context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        if (!written) context.contentResolver.delete(uri, null, null)
        written
    }.getOrDefault(false)
