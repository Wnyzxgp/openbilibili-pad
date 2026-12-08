package com.openbili.pad.ui.login

import com.openbili.pad.util.runCatchingCancellable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.QrPoll
import com.openbili.pad.data.network.AppAuthScope
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.generateQrBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * TV 端扫码授权：换取 App 的 access_key，用于请求 app-room 弹幕接口（下发 7824 端口）。
 */
class TvLoginViewModel : ViewModel() {

    data class State(
        val qrUrl: String = "",
        val status: String = "正在获取二维码…",
        val done: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var qrJob: Job? = null
    private var pollJob: Job? = null

    /** 刷新二维码：取消上一轮轮询，避免旧码的响应覆盖新状态 */
    fun refresh() {
        qrJob?.cancel()
        pollJob?.cancel()
        qrJob = viewModelScope.launch {
            _state.value = State(status = "正在获取二维码…")
            runCatchingCancellable { AppContainer.authRepository.createTvQr() }
                .onSuccess { (url, code) ->
                    _state.value = State(qrUrl = url, status = "请用 B 站手机客户端扫码授权")
                    pollJob?.cancel()
                    pollJob = viewModelScope.launch { poll(code) }
                }
                .onFailure {
                    _state.value = State(error = com.openbili.pad.data.network.Errors.friendly(it, "二维码获取失败"))
                }
        }
    }

    /** 关闭弹窗时停止轮询 */
    fun stop() {
        qrJob?.cancel()
        pollJob?.cancel()
        qrJob = null
        pollJob = null
    }

    private suspend fun poll(authCode: String) {
        while (currentCoroutineContext().isActive) {
            delay(2500)
            when (val result = AppContainer.authRepository.pollTvQr(authCode)) {
                is QrPoll.Success -> {
                    _state.value = _state.value.copy(status = "授权成功，直播弹幕已开启", done = true)
                    return
                }

                is QrPoll.Scanned -> _state.value =
                    _state.value.copy(status = "已扫码，请在手机上确认")

                is QrPoll.Expired -> {
                    _state.value = _state.value.copy(status = "二维码已过期，请刷新")
                    return
                }

                is QrPoll.Waiting -> Unit
                is QrPoll.Failure -> _state.value =
                    _state.value.copy(status = result.message)
            }
        }
    }
}

@Composable
fun TvLoginDialog(
    onDismiss: () -> Unit,
    viewModel: TvLoginViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalBiliPalette.current
    // 每次打开都重新申请二维码，避免复用上一次的扫码结果
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { viewModel.stop() }
    }

    Dialog(onDismissRequest = { viewModel.stop(); onDismiss() }) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "App 端授权（扫码）",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "扫码后获得本机 App 授权，用于：${AppAuthScope.USES}",
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))

            if (state.qrUrl.isNotBlank()) {
                val bitmap = androidx.compose.runtime.remember(state.qrUrl) {
                    generateQrBitmap(state.qrUrl, 560)
                }
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "授权二维码",
                        modifier = Modifier.size(200.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = state.status,
                fontSize = 12.5.sp,
                color = if (state.done) palette.blue else palette.textSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(18.dp))
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                if (!state.done) {
                    Text(
                        text = "刷新二维码",
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt)
                            .clickable { viewModel.refresh() }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = if (state.done) "完成" else "关闭",
                    fontSize = 13.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.pink.copy(alpha = 0.12f))
                        .clickable { onDismiss() }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}
