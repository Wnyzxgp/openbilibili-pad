package com.openbili.pad.ui.components

import com.openbili.pad.util.runCatchingCancellable
import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.data.model.EmojiPack
import com.openbili.pad.ui.theme.LocalBiliPalette

/**
 * 评论表情面板：数据来自 `x/emote/user/panel?business=reply`（与原生同款）。
 * 点表情时把 `[表情名]` 追加进输入框，发送时原样提交，由服务端渲染成图片。
 */
@Composable
fun EmojiPanel(
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    var packs by remember { mutableStateOf<List<EmojiPack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        packs = runCatchingCancellable { com.openbili.pad.AppContainer.repository.emojiPanel() }
            .getOrDefault(emptyList())
        loading = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        when {
            loading -> Box(
                Modifier.fillMaxWidth().height(96.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = palette.pink,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }

            packs.isEmpty() -> Box(
                Modifier.fillMaxWidth().height(72.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("表情加载失败，稍后再试", fontSize = 11.5.sp, color = palette.textSecondary)
            }

            else -> {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(packs) { index, pack ->
                        Text(
                            text = pack.name,
                            fontSize = 11.sp,
                            fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (index == selected) palette.pink else palette.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (index == selected) palette.pink.copy(alpha = 0.10f)
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                )
                                .clickable { selected = index }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                val emotes = packs[selected.coerceIn(0, packs.lastIndex)].emotes
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(44.dp),
                    modifier = Modifier.fillMaxWidth().height(168.dp),
                ) {
                    items(count = emotes.size) { i ->
                        val emote = emotes[i]
                        BiliAsyncImage(
                            model = emote.url,
                            contentDescription = emote.text,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onPick(emote.text) }
                                .padding(2.dp),
                        )
                    }
                }
            }
        }
    }
}
