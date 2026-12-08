package com.openbili.pad.ui.relation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 新建 / 重命名分组：输入 + 即时校验（空、超长、重名） */
@Composable
fun GroupNameDialog(
    title: String,
    initial: String,
    existing: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<GroupNameError?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = palette.textPrimary) },
        text = {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.background, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            error = null
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.pink),
                        decorationBox = { inner ->
                            if (text.isEmpty()) {
                                Text("分组名称", color = palette.textSecondary)
                            }
                            inner()
                        },
                    )
                    Text("${text.trim().length}/${RelationGroupRules.MAX_NAME_LENGTH}",
                        color = palette.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                val message = when (error) {
                    GroupNameError.EMPTY -> "名称不能为空"
                    GroupNameError.TOO_LONG -> "名称最多 ${RelationGroupRules.MAX_NAME_LENGTH} 个字"
                    GroupNameError.DUPLICATE -> "已有同名分组"
                    null -> null
                }
                if (message != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, color = palette.danger, style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val err = RelationGroupRules.validateName(text, existing)
                if (err != null) {
                    error = err
                } else {
                    onConfirm(text.trim())
                    onDismiss()
                }
            }) { Text("保存", color = palette.pink) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        },
        containerColor = palette.surface,
        tonalElevation = 0.dp,
    )
}

/** 把某个 UP 放进一个或多个分组；不勾选任何项时只保留默认分组 */
@Composable
fun SetGroupsDialog(
    groups: List<RelationGroup>,
    initial: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    val palette = LocalBiliPalette.current
    var selected by remember { mutableStateOf(initial) }
    val ordered = remember(groups) { RelationGroupRules.orderGroups(groups) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置分组", color = palette.textPrimary) },
        text = {
            Column {
                Text("不选择任何分组时，只放在默认分组。", color = palette.textSecondary,
                    style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(ordered, key = { it.tagId }) { group ->
                        val checked = selected.contains(group.tagId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = toggleGroupSelection(selected, group.tagId)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    selected = if (on) {
                                        toggleGroupSelection(selected, group.tagId)
                                    } else {
                                        selected - group.tagId
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = palette.pink),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                group.name,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text("${group.count}", color = palette.textSecondary,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(selected)
                onDismiss()
            }) { Text("保存", color = palette.pink) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        },
        containerColor = palette.surface,
        tonalElevation = 0.dp,
    )
}
