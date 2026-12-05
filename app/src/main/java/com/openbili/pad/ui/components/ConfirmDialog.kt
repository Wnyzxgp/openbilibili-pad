package com.openbili.pad.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 统一确认框：危险操作（删除/清空/退出）先确认，避免误触不可撤销。 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = true,
) {
    val palette = LocalBiliPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = palette.textPrimary) },
        text = { Text(message, color = palette.textSecondary) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) {
                Text(confirmText, color = if (danger) palette.danger else palette.pink)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = palette.textSecondary)
            }
        },
        containerColor = palette.surface,
        tonalElevation = 0.dp,
    )
}
