package com.openbili.pad.ui.regions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 常用分区（rid 与网页版一致） */
data class RegionEntry(val rid: Int, val name: String)

val commonRegions: List<RegionEntry> = listOf(
    RegionEntry(1, "动画"),
    RegionEntry(3, "音乐"),
    RegionEntry(4, "游戏"),
    RegionEntry(36, "知识"),
    RegionEntry(188, "科技"),
    RegionEntry(234, "运动"),
    RegionEntry(223, "汽车"),
    RegionEntry(160, "生活"),
    RegionEntry(211, "美食"),
    RegionEntry(217, "动物圈"),
    RegionEntry(119, "鬼畜"),
    RegionEntry(155, "时尚"),
    RegionEntry(202, "资讯"),
    RegionEntry(5, "娱乐"),
    RegionEntry(181, "影视"),
    RegionEntry(177, "纪录片"),
    RegionEntry(23, "电影"),
    RegionEntry(11, "电视剧"),
    RegionEntry(71, "综艺"),
    RegionEntry(168, "国创"),
)

@Composable
fun RegionsScreen(
    onBack: () -> Unit,
    onOpenRegion: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = "全部分区",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 200.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(commonRegions, key = { it.rid }) { region ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.4f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceAlt)
                        .clickable { onOpenRegion(region.rid, region.name) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = region.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                    )
                }
            }
        }
    }
}
