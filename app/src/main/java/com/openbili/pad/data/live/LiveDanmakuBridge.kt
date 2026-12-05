package com.openbili.pad.data.live

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * 用 WebView（Chromium 的 WebSocket 实现）接收直播弹幕。
 *
 * OkHttp 直连时服务端在认证帧后立刻断连，而同一份 token/报文在别的客户端可用，
 * 所以改用浏览器内核的 WS 栈；解析和心跳都在 JS 里做，只把结果回传给 Kotlin。
 */
class LiveDanmakuBridge(context: Context) {

    private val appContext = context.applicationContext

    var onDanmaku: ((user: String, text: String) -> Unit)? = null
    var onStatus: ((status: String) -> Unit)? = null

    private var lastConnectKey: String? = null

    inner class JsInterface {
        @JavascriptInterface
        fun onDanmaku(user: String, text: String) {
            onDanmaku?.invoke(user, text)
        }

        @JavascriptInterface
        fun onStatus(status: String) {
            Log.i("LiveDanmaku", "js status=$status")
            onStatus?.invoke(status)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun buildWebView(): WebView = WebView(appContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.blockNetworkImage = true
        addJavascriptInterface(JsInterface(), "Android")
        webViewClient = WebViewClient()
        setBackgroundColor(0x00000000)
        alpha = 0f
    }

    fun connect(webView: WebView, roomId: Long, token: String, host: String) {
        val key = "$roomId/$token"
        if (key == lastConnectKey) return
        lastConnectKey = key
        val html = buildHtml(roomId, token, host)
        webView.loadDataWithBaseURL("https://live.bilibili.com", html, "text/html", "utf-8", null)
    }

    private fun buildHtml(roomId: Long, token: String, host: String): String = """
<!DOCTYPE html>
<html><head><meta charset="utf-8"></head>
<body>
<script>
(function () {
  const ROOM = $roomId;
  const TOKEN = ${jsString(token)};
  const URL = "wss://$host/sub";

  function status(s) { Android.onStatus(s); }

  function packet(op, bodyText) {
    const body = new TextEncoder().encode(bodyText);
    const buf = new ArrayBuffer(16 + body.length);
    const dv = new DataView(buf);
    dv.setInt32(0, 16 + body.length);
    dv.setInt16(4, 16);
    dv.setInt16(6, 1);
    dv.setInt32(8, op);
    dv.setInt32(12, 1);
    new Uint8Array(buf).set(body, 16);
    return buf;
  }

  let ws = null;
  let heartbeat = null;

  function connect() {
    ws = new WebSocket(URL);    ws.binaryType = "arraybuffer";

    ws.onopen = function () {
      status("open");
      const auth = JSON.stringify({
        uid: 0, roomid: ROOM, protover: 2, platform: "web", type: 2, key: TOKEN
      });
      ws.send(packet(7, auth));
      if (heartbeat) clearInterval(heartbeat);
      heartbeat = setInterval(function () {
        if (ws && ws.readyState === 1) ws.send(packet(2, "[object Object]"));
      }, 30000);
    };

    ws.onmessage = function (ev) {
      if (typeof ev.data === "string") return;
      const data = new Uint8Array(ev.data);
      let off = 0;
      while (off + 16 <= data.length) {
        const dv = new DataView(data.buffer, data.byteOffset + off);
        const len = dv.getInt32(0);
        const hlen = dv.getInt16(4);
        const op = dv.getInt32(8);
        if (len < 16 || off + len > data.length) break;
        const body = data.slice(off + hlen, off + len);
        off += len;
        if (op === 5) handleBody(body);
        if (op === 8) status("auth:" + new TextDecoder().decode(body));
      }
    };

    ws.onclose = function (e) { status("close:" + e.code); setTimeout(connect, 3000); };
    ws.onerror = function () { status("error"); };
  }

  function handleBody(body) {
    let text;
    try { text = new TextDecoder().decode(body); } catch (e) { return; }
    text.split("\u0000").forEach(function (chunk) {
      if (!chunk || chunk.indexOf("DANMU_MSG") < 0) return;
      try {
        const obj = JSON.parse(chunk);
        if (obj.cmd !== "DANMU_MSG") return;
        const info = obj.info;
        const content = info[1];
        const user = info[2][1];
        Android.onDanmaku(user, content);
      } catch (e) { }
    });
  }

  connect();

  // 对照测试：公共 echo 服务，用于判断设备/网络是否放行 WebSocket 二进制帧
  (function () {
    try {
      const echo = new WebSocket("wss://ws.postman-echo.com/raw");
      echo.binaryType = "arraybuffer";
      echo.onopen = function () {
        status("echo-open");
        echo.send(new TextEncoder().encode("ping"));
      };
      echo.onmessage = function (ev) { status("echo-recv"); };
      echo.onclose = function (e) { status("echo-close:" + e.code); };
      echo.onerror = function () { status("echo-error"); };
    } catch (e) { status("echo-throw"); }
  })();
})();
</script>
</body></html>
""".trimIndent()

    private fun jsString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
