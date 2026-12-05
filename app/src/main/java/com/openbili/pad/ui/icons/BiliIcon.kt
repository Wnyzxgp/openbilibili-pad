package com.openbili.pad.ui.icons

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.R

/**
 * 原生 iconfont：字体直接取自官方 App 的 `assets/iconfont.ttf`，
 * 码点按官方字形逐个人工核对（见 `tools/render_iconfont_sheet.py` 生成的对照图）。
 *
 * 用法：`BiliIcon(BiliIcons.Like, size = 18.dp, tint = palette.textPrimary)`
 */
object BiliIcons {
    const val Back: String = "\uea01"
    const val Play: String = "\ueaf7"
    const val Pause: String = "\ueae2"
    const val Fullscreen: String = "\uea15"
    const val ExitFullscreen: String = "\uea16"

    const val Search: String = "\ueacc"
    const val Menu: String = "\ueacd"
    const val More: String = "\uead8"

    const val Like: String = "\ueab3"
    const val LikeFilled: String = "\ueab2"
    const val Coin: String = "\ueb6a"
    const val Star: String = "\ueb1f"
    const val StarFilled: String = "\ueb1d"
    const val Comment: String = "\uea5d"
    const val Danmaku: String = "\uea5e"
    const val Share: String = "\uea43"
    const val Send: String = "\ueae0"
    const val Person: String = "\ueae7"
    const val Subtitle: String = "\ueb1b"
    const val Quality: String = "\ueabf"
    const val Settings: String = "\ueb91"
    const val Forward: String = "\uea13"
    const val History: String = "\uea6e"
    const val Message: String = "\uea94"
    const val ChevronRight: String = "\uea1b"
    const val Close: String = "\ueb43"
    const val Plus: String = "\ueaff"
}

private val iconFontFamily: FontFamily by lazy {
    FontFamily(Font(R.font.bili_iconfont))
}

/** 渲染一个原生图标（字体字形） */
@Composable
fun BiliIcon(
    icon: String,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tint: Color = Color.Unspecified,
    alpha: Float = 1f,
    fontSize: TextUnit = (size.value * 1.05f).sp,
) {
    BasicText(
        text = icon,
        modifier = modifier,
        style = TextStyle(
            fontFamily = iconFontFamily,
            fontSize = fontSize,
            color = if (tint == Color.Unspecified) Color.Unspecified else tint.copy(alpha = alpha),
        ),
    )
}
