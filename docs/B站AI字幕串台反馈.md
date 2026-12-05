# B 站 AI 字幕接口返回其他视频字幕的问题反馈

> 反馈对象：哔哩哔哩开放平台 / 播放器接口团队
> 提交人：GuaPi（B 站 UID：97243353）
> 联系方式：+VX 18372227886
> 日期：2026-11-18

---

## 一、问题概述

调用 `x/player/v2` 获取视频字幕轨道时，返回的 `ai-zh`（AI 字幕）轨道
**内容与请求的视频无关**：同一 `aid/cid/bvid` 连续请求，会随机返回其他视频的 AI 字幕文件。

表现为客户端播放 A 视频时显示 B 视频的字幕，刷新/切换视频后随机出现。

## 二、复现环境

| 项 | 值 |
|---|---|
| 接口 | `GET https://api.bilibili.com/x/player/v2` |
| 参数 | `aid`、`cid`、`bvid`（均取自 `x/web-interface/view` 返回值，三者一致） |
| 登录态 | 已登录（携带 SESSDATA Cookie） |
| 客户端 | Android 平板客户端（自研，Android 14） |
| 时间 | 2026-11-17 23:40 ~ 23:55（UTC+8） |

示例请求（`BV15es76gEgL`，【2026全球总决赛】11月15日 GEN vs BLG）：

```
GET https://api.bilibili.com/x/player/v2?aid=117616622439632&cid=43611326038&bvid=BV15es76gEgL
```

## 三、实测数据

### 3.1 同一请求连续 6 次，返回 6 个不同的字幕文件

| 次数 | 返回字幕内容首句 | 字幕条数 |
|---|---|---|
| 1 | 战士们 | 1420 |
| 2 | 好各位久等 | 705 |
| 3 | 女人刑满释放… | 598 |
| 4 | 魔镜魔镜 | 93 |
| 5 | 大家好 | 245 |
| 6 | [本节目包含UNOVE广告] | 824 |

### 3.2 已排除客户端因素

以下调整均**不能**让结果稳定，仍随机返回无关字幕：

- 请求加随机参数 `&_=时间戳`（破 CDN 缓存）
- `Referer` 改为该视频播放页 `https://www.bilibili.com/video/{bvid}`
- 改用 Wbi 签名接口 `x/player/wbi/v2`（带 `w_rid`、`wts`）
- 仅传 `aid+cid` / `cid+bvid`，不传 `bvid`

### 3.3 返回体片段（已脱敏）

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "aid": 117616622439632,
    "bvid": "BV15es76gEgL",
    "cid": 43611326038,
    "subtitle": {
      "subtitles": [
        {
          "id": 1607875537379052032,
          "lan": "ai-zh",
          "lan_doc": "中文",
          "subtitle_url": "//aisubtitle.hdslb.com/bfs/ai_subtitle/prod/…（每次请求都不同）"
        }
      ]
    }
  }
}
```

## 四、影响

- 客户端信任该接口展示字幕时，会向用户显示**与视频无关的内容**，体验严重受损
- 用户无法自行判断是客户端 bug 还是接口问题，容易误判为客户端质量问题

## 五、期望

1. 修复 `x/player/v2` 中 `ai-zh` 轨道与 `aid/cid` 的关联，保证同一视频返回稳定且正确的字幕文件
2. 或在文档中说明 AI 字幕的正确获取方式（如需额外签名/参数/独立接口）
3. 如 AI 字幕暂不可用，建议接口直接返回空 `subtitles`，而不是返回其他视频的字幕文件

## 六、附录：客户端侧证据日志

```
SubProbe: tracks req aid=117616622439632 cid=43611326038 bvid=BV15es76gEgL
SubProbe: ai-only tracks -> skip (aid=117616622439632 cid=43611326038)
SubProbe: apply bvid=BV15es76gEgL cid=43611326038 label= cues=0
```

> 客户端最终策略：仅使用官方字幕轨道（`lan` 非 `ai-*`），丢弃 `ai-zh`，以规避串台。
> 附：同一接口在 2026-11-17 23:40 前后多次请求，字幕 URL 与内容均不一致，可复现。
