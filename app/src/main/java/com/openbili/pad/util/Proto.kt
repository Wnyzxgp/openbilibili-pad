package com.openbili.pad.util

/**
 * 极简 protobuf 读取（只处理 varint / length-delimited / fixed32 / fixed64）。
 *
 * 用于解析 gRPC 响应：不引入 protobuf 运行时，字段号按需硬编码。
 */
object Proto {

    sealed class Value {
        data class Varint(val value: Long) : Value()
        data class Bytes(val value: ByteArray) : Value()
    }

    /** 解析一层字段：字段号 -> 值列表 */
    fun parse(data: ByteArray): Map<Int, List<Value>> {
        val out = LinkedHashMap<Int, MutableList<Value>>()
        var pos = 0
        while (pos < data.size) {
            val (key, next) = readVarint(data, pos) ?: break
            pos = next
            val field = (key ushr 3).toInt()
            when ((key and 0x7).toInt()) {
                0 -> {
                    val (value, next2) = readVarint(data, pos) ?: break
                    pos = next2
                    out.getOrPut(field) { mutableListOf() }.add(Value.Varint(value))
                }

                2 -> {
                    val (length, next2) = readVarint(data, pos) ?: break
                    pos = next2
                    val end = (pos + length).toInt()
                    if (length < 0 || end > data.size) break
                    out.getOrPut(field) { mutableListOf() }
                        .add(Value.Bytes(data.copyOfRange(pos, end)))
                    pos = end
                }

                5 -> pos += 4
                1 -> pos += 8
                else -> return out
            }
        }
        return out
    }

    fun bytes(fields: Map<Int, List<Value>>, field: Int): List<ByteArray> =
        fields[field].orEmpty().filterIsInstance<Value.Bytes>().map { it.value }

    fun firstBytes(fields: Map<Int, List<Value>>, field: Int): ByteArray? =
        bytes(fields, field).firstOrNull()

    fun int(fields: Map<Int, List<Value>>, field: Int, default: Int = 0): Int =
        (fields[field].orEmpty().firstOrNull() as? Value.Varint)?.value?.toInt() ?: default

    fun text(fields: Map<Int, List<Value>>, field: Int): String? =
        firstBytes(fields, field)?.decodeToString()?.takeIf { it.isNotBlank() }

    /** 简易写码器：只支持 varint 与 length-delimited */
    class Writer {
        private val out = java.io.ByteArrayOutputStream()

        fun varint(field: Int, value: Long) {
            if (value == 0L) return
            tag(field, 0)
            rawVarint(value)
        }

        fun bytes(field: Int, value: ByteArray) {
            tag(field, 2)
            rawVarint(value.size.toLong())
            out.write(value)
        }

        fun build(): ByteArray = out.toByteArray()

        private fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())

        private fun rawVarint(value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
        }
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int>? {
        var pos = start
        var result = 0L
        var shift = 0
        while (pos < data.size) {
            val byte = data[pos].toInt()
            pos++
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return result to pos
            shift += 7
            if (shift > 63) return null
        }
        return null
    }
}
/** 用 DSL 拼一段 protobuf 字节 */
internal inline fun protoBytes(block: Proto.Writer.() -> Unit): ByteArray =
    Proto.Writer().apply(block).build()