package com.openbili.pad.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.Account
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.generateQrBitmap
import kotlinx.coroutines.delay

@Composable
fun LoginDialog(
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
    viewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
) {
    val p = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.start() }
    DisposableEffect(Unit) { onDispose { viewModel.stop() } }
    LaunchedEffect(state) {
        if (state is LoginUiState.Success) {
            delay(800)
            onLoggedIn()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(shape = RoundedCornerShape(16.dp), color = p.surface) {
            Column(
                modifier = Modifier
                    .width(380.dp)
                    .padding(horizontal = 28.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "扫码登录",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "打开哔哩哔哩手机客户端 · 扫一扫",
                    fontSize = 12.5.sp,
                    color = p.textSecondary,
                )
                Spacer(Modifier.height(20.dp))

                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val current = state) {
                        is LoginUiState.Loading -> CircularProgressIndicator(
                            color = p.pink,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )

                        is LoginUiState.Error -> Text(
                            text = current.message,
                            fontSize = 12.sp,
                            color = p.danger,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp),
                        )

                        is LoginUiState.Qr -> {
                            val bitmap = remember(current.url) { generateQrBitmap(current.url, 640) }
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "登录二维码",
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp)
                                    .alpha(if (current.status == QrStatus.EXPIRED) 0.12f else 1f),
                            )
                            if (current.status == QrStatus.EXPIRED) {
                                Text("二维码已失效", color = Color(0xFF61666D), fontSize = 13.sp)
                            }
                        }

                        is LoginUiState.Success -> Text(
                            text = "✓",
                            fontSize = 64.sp,
                            color = p.success,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = statusText(state),
                    fontSize = 13.sp,
                    color = if (state is LoginUiState.Success) p.success else p.textSecondary,
                )

                if ((state as? LoginUiState.Qr)?.status == QrStatus.EXPIRED) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { viewModel.start() }) { Text("刷新二维码") }
                }

                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onDismiss) {
                    Text("取消", color = p.textSecondary, fontSize = 13.sp)
                }
            }
        }
    }
}

private fun statusText(state: LoginUiState): String = when (state) {
    is LoginUiState.Loading -> "正在获取二维码…"
    is LoginUiState.Error -> "获取失败，请点击重试"
    is LoginUiState.Success -> "登录成功"
    is LoginUiState.Qr -> when (state.status) {
        QrStatus.WAITING -> "请使用哔哩哔哩手机客户端扫码"
        QrStatus.SCANNED -> "扫码成功，请在手机上确认登录"
        QrStatus.EXPIRED -> "二维码已过期"
    }
}

@Composable
fun AccountDialog(
    account: Account?,
    onLogout: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (account == null) return
    val p = LocalBiliPalette.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = p.surface) {
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = account.face,
                    contentDescription = account.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = account.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.textPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "UID ${account.mid} · LV${account.level}",
                    fontSize = 12.sp,
                    color = p.textSecondary,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onLogout,
                    colors = ButtonDefaults.buttonColors(containerColor = p.pink),
                ) {
                    Text("退出登录")
                }
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = p.textSecondary, fontSize = 13.sp)
                }
            }
        }
    }
}
