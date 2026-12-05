package com.openbili.pad.data.model

/** 评论区接口 */
data class ReplyResponse(
    val replies: List<ReplyDto>? = null,
    val page: ReplyPage? = null,
    val is_end: Boolean = false,
)

data class ReplyPage(
    val count: Int = 0,
    val num: Int = 0,
    val size: Int = 0,
)

data class ReplyDto(
    val rpid: Long = 0,
    val mid: Long = 0,
    val member: ReplyMember? = null,
    val content: ReplyContent? = null,
    val like: Long = 0,
    val ctime: Long = 0,
    val rcount: Long = 0,
    val replies: List<ReplyDto>? = null,
)

data class ReplyMember(
    val uname: String = "",
    val avatar: String = "",
    val level_info: LevelInfo? = null,
    val pendant: GarbImage? = null,
    val nameplate: Nameplate? = null,
    val user_sailing_v2: UserSailingV2? = null,
)

/** 数字装扮卡（user_sailing_v2.card_bg）：角色图 + NO.编号 */
data class UserSailingV2(
    val card_bg: CardBg? = null,
)

data class CardBg(
    val image: String = "",
    val fan: CardFan? = null,
)

data class CardFan(
    val number: Long = 0,
    val num_prefix: String = "",
    val num_desc: String = "",
    val color: String = "",
    val color_format: CardColorFormat? = null,
)

/** 官方配色：color_format.colors 为渐变色（#RRGGBBAA），gradients 为百分比 */
data class CardColorFormat(
    val colors: List<String>? = null,
    val gradients: List<Int>? = null,
)

/** 头像挂件（装扮/大航海） */
data class GarbImage(
    val image: String = "",
    val name: String = "",
)

/** 粉丝牌 */
data class Nameplate(
    val image: String = "",
    val image_small: String = "",
    val name: String = "",
    val level: String = "",
)

data class ReplyContent(val message: String = "")

/** 界面用评论 */
data class Comment(
    val id: Long,
    /** 评论作者 mid，用来判断是不是自己的评论 */
    val mid: Long = 0,
    val user: String,
    val avatar: String,
    val level: Int,
    val text: String,
    val like: Long,
    val timeSec: Long,
    val replyCount: Long,
    val previews: List<CommentPreview>,
    /** 头像挂件（装扮/大航海挂件）图 */
    val pendant: String = "",
    /** 粉丝牌图片（nameplate） */
    val nameplate: String = "",
    val nameplateName: String = "",
    /** 数字装扮卡（评论右侧「小人 + NO.编号」） */
    val cardImage: String = "",
    val cardPrefix: String = "",
    val cardNumber: String = "",
    val cardColor: String = "",
    /** 官方渐变色（RRGGBBAA 格式，处理在 UI 层） */
    val cardColors: List<String> = emptyList(),
    /** 本地乐观插入的评论：服务端回读前用于去重/保留，不参与服务端排序 */
    val local: Boolean = false,
)

data class CommentPreview(
    val user: String,
    val text: String,
)

/** 楼中楼展开状态 */
data class CommentThread(
    val replies: List<Comment> = emptyList(),
    val loading: Boolean = false,
    val end: Boolean = false,
    val expanded: Boolean = false,
    /** 楼中楼当前页（1 起） */
    val page: Int = 1,
)

fun ReplyDto.toComment(): Comment = Comment(
    id = rpid,
    mid = mid,
    user = member?.uname.orEmpty(),
    avatar = httpsify(member?.avatar.orEmpty()),
    level = member?.level_info?.current_level ?: 0,
    text = content?.message.orEmpty(),
    like = like,
    timeSec = ctime,
    replyCount = rcount,
    pendant = httpsify(member?.pendant?.image.orEmpty()),
    cardImage = httpsify(member?.user_sailing_v2?.card_bg?.image.orEmpty()),
    cardPrefix = member?.user_sailing_v2?.card_bg?.fan?.num_prefix.orEmpty(),
    cardNumber = member?.user_sailing_v2?.card_bg?.fan?.num_desc.orEmpty(),
    cardColor = member?.user_sailing_v2?.card_bg?.fan?.color.orEmpty(),
    cardColors = member?.user_sailing_v2?.card_bg?.fan?.color_format?.colors.orEmpty(),
    nameplate = httpsify(member?.nameplate?.image.orEmpty()),
    nameplateName = member?.nameplate?.name.orEmpty(),
    previews = replies.orEmpty().take(2).map {
        CommentPreview(
            user = it.member?.uname.orEmpty(),
            text = it.content?.message.orEmpty(),
        )
    },
)
