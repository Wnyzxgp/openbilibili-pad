package com.openbili.pad.debug

/**
 * 解析调试规则的查询参数。
 *
 * 支持：
 *  - 单条字符串：`--es param "qn=80"`
 *  - 字符串数组：`--esa param "qn=80","foo=1"`
 *  - 单条里用逗号/分号分隔多个：`--es param "qn=80,foo=1"`
 *
 * 只接受 `key=value`；非法片段忽略。调用方应在「有 param extra 但解析结果为空」时拒绝规则，
 * 避免静默退化成只按 host/path 匹配。
 */
internal object DebugParamParser {

    fun parse(raw: List<String>): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.forEach { chunk ->
            chunk.split(',', ';').forEach { pair ->
                val i = pair.indexOf('=')
                if (i > 0 && i < pair.length - 1) {
                    val key = pair.substring(0, i).trim()
                    val value = pair.substring(i + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) out[key] = value
                }
            }
        }
        return out
    }
}
