package com.openbili.pad.data.model

/** 直播推荐列表 */
data class LiveListData(val recommend_room_list: List<LiveRoomDto>? = null)

data class LiveRoomDto(
    val roomid: Long = 0,
    val title: String = "",
    val uname: String = "",
    val cover: String = "",
    val online: Long = 0,
    val area_v2_name: String = "",
    val face: String = "",
)

data class LiveRoom(
    val roomId: Long,
    val title: String,
    val uname: String,
    val cover: String,
    val area: String,
    val online: Long,
    /** 是否正在直播（关注列表里会有未开播的主播） */
    val isLive: Boolean = true,
)

fun LiveRoomDto.toRoom(): LiveRoom = LiveRoom(
    roomId = roomid,
    title = title,
    uname = uname,
    cover = httpsify(cover),
    area = area_v2_name,
    online = online,
)

/** 直播取流 */
data class LivePlayData(val playurl_info: LivePlayUrlInfo? = null)

data class LivePlayUrlInfo(val playurl: LivePlayUrl? = null)

data class LivePlayUrl(val stream: List<LiveStream>? = null)

data class LiveStream(
    val protocol_name: String = "",
    val format: List<LiveFormat>? = null,
)

data class LiveFormat(
    val format_name: String = "",
    val codec: List<LiveCodec>? = null,
)

data class LiveCodec(
    val codec_name: String = "",
    val base_url: String = "",
    val url_info: List<LiveUrlInfo>? = null,
)

data class LiveUrlInfo(
    val host: String = "",
    val extra: String = "",
)

/** 直播间详情 */
data class LiveRoomInfoData(
    val room_info: LiveRoomInfoDto? = null,
    val anchor_info: LiveAnchorInfo? = null,
)

data class LiveRoomInfoDto(
    val title: String = "",
    val description: String = "",
    val area_name: String = "",
    val tags: String = "",
    val online: Long = 0,
    val cover: String = "",
    val keyframe: String = "",
)

data class LiveAnchorInfo(val base_info: LiveAnchorBase? = null)

data class LiveAnchorBase(
    val uname: String = "",
    val face: String = "",
    val mid: Long = 0,
)

data class LiveRoomInfo(
    val title: String,
    val uname: String,
    val face: String,
    val area: String,
    val description: String,
    val online: Long,
    val tags: String,
    val cover: String,
    val mid: Long = 0,
)

/** 弹幕服务器信息（新版 getDanmuInfo / 旧版 getConf 都兼容） */
data class LiveDanmuInfoData(
    val token: String = "",
    val host: String = "",
    val host_list: List<LiveDanmuHost>? = null,
)

data class LiveDanmuHost(
    val host: String = "",
    val port: Int = 2243,
    val wss_port: Int = 443,
)

fun LiveRoomInfoData.toInfo(): LiveRoomInfo = LiveRoomInfo(
    title = room_info?.title.orEmpty(),
    uname = anchor_info?.base_info?.uname.orEmpty(),
    face = httpsify(anchor_info?.base_info?.face.orEmpty()),
    area = room_info?.area_name.orEmpty(),
    description = room_info?.description.orEmpty(),
    online = room_info?.online ?: 0,
    tags = room_info?.tags.orEmpty(),
    cover = httpsify(room_info?.keyframe.orEmpty().ifBlank { room_info?.cover.orEmpty() }),
    mid = anchor_info?.base_info?.mid ?: 0,
)

