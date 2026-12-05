package com.openbili.pad.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.openbili.pad.R

/**
 * B 站等级徽章：直接使用原生 APK 里的 user_level_N 图标（0-9）。
 * 用 when 映射到 R.drawable，避免 getIdentifier 反射（lint: DiscouragedApi）。
 */
@Composable
fun LevelBadge(level: Int, modifier: Modifier = Modifier) {
    val resId = when (level.coerceIn(0, 9)) {
        0 -> R.drawable.bili_level_0
        1 -> R.drawable.bili_level_1
        2 -> R.drawable.bili_level_2
        3 -> R.drawable.bili_level_3
        4 -> R.drawable.bili_level_4
        5 -> R.drawable.bili_level_5
        6 -> R.drawable.bili_level_6
        7 -> R.drawable.bili_level_7
        8 -> R.drawable.bili_level_8
        else -> R.drawable.bili_level_9
    }
    Image(
        painter = painterResource(id = resId),
        contentDescription = "LV$level",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(14.dp),
    )
}
