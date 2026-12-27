package ru.shapovalov.bedlam.core.routing.domain.model

import ru.shapovalov.hysteria.api.parseNumericIpOrNull

sealed interface Cidr {
    val prefixLength: Int
    val networkBytes: ByteArray
    val byteCount: Int get() = networkBytes.size
    val bitCount: Int get() = byteCount * 8

    fun asString(): String

    data class V4(
        override val networkBytes: ByteArray,
        override val prefixLength: Int,
    ) : Cidr {
        init {
            require(networkBytes.size == 4) { "IPv4 needs 4 bytes" }
            require(prefixLength in 0..32) { "IPv4 prefix length out of range: $prefixLength" }
            require(isNormalized(networkBytes, prefixLength)) {
                "IPv4 networkBytes must be normalized to the prefix"
            }
        }

        override fun asString(): String = bytesToIpv4(networkBytes) + "/" + prefixLength

        override fun equals(other: Any?): Boolean =
            other is V4 && prefixLength == other.prefixLength &&
                    networkBytes.contentEquals(other.networkBytes)

        override fun hashCode(): Int = networkBytes.contentHashCode() * 31 + prefixLength
    }

    data class V6(
        override val networkBytes: ByteArray,
        override val prefixLength: Int,
    ) : Cidr {
        init {
            require(networkBytes.size == 16) { "IPv6 needs 16 bytes" }
            require(prefixLength in 0..128) { "IPv6 prefix length out of range: $prefixLength" }
            require(isNormalized(networkBytes, prefixLength)) {
                "IPv6 networkBytes must be normalized to the prefix"
            }
        }

        override fun asString(): String = bytesToIpv6(networkBytes) + "/" + prefixLength

        override fun equals(other: Any?): Boolean =
            other is V6 && prefixLength == other.prefixLength &&
                    networkBytes.contentEquals(other.networkBytes)

        override fun hashCode(): Int = networkBytes.contentHashCode() * 31 + prefixLength
    }

    companion object {
        fun parse(s: String): Cidr {
            val slash = s.indexOf('/')
            require(slash > 0) { "Missing '/' in CIDR: $s" }
            val addr = s.substring(0, slash)
            val prefix = s.substring(slash + 1).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid prefix: $s")
            val bytes = requireNotNull(parseNumericIpOrNull(addr)) { "Invalid IP address: $addr" }
            return when (bytes.size) {
                4 -> V4(normalize(bytes, prefix), prefix)
                16 -> V6(normalize(bytes, prefix), prefix)
                else -> error("unreachable")
            }
        }

        fun parseV4(s: String): V4 = parse(s) as? V4
            ?: throw IllegalArgumentException("Expected IPv4 CIDR: $s")

        fun parseV6(s: String): V6 = parse(s) as? V6
            ?: throw IllegalArgumentException("Expected IPv6 CIDR: $s")

        fun parseOrNull(s: String): Cidr? = runCatching { parse(s) }.getOrNull()
    }
}

internal fun isNormalized(bytes: ByteArray, prefixLength: Int): Boolean {
    val totalBits = bytes.size * 8
    if (prefixLength >= totalBits) return true
    val fullBytes = prefixLength / 8
    val remainingBits = prefixLength % 8
    if (remainingBits != 0) {
        val hostMask = (1 shl (8 - remainingBits)) - 1
        if ((bytes[fullBytes].toInt() and hostMask) != 0) return false
    }
    val firstZeroByte = if (remainingBits == 0) fullBytes else fullBytes + 1
    for (i in firstZeroByte until bytes.size) {
        if (bytes[i].toInt() != 0) return false
    }
    return true
}

internal fun normalize(bytes: ByteArray, prefixLength: Int): ByteArray {
    val result = bytes.copyOf()
    val totalBits = result.size * 8
    if (prefixLength >= totalBits) return result
    val fullBytes = prefixLength / 8
    val remainingBits = prefixLength % 8
    if (remainingBits != 0) {
        val mask = (0xFF shl (8 - remainingBits)) and 0xFF
        result[fullBytes] = (result[fullBytes].toInt() and mask).toByte()
    }
    val firstZeroByte = if (remainingBits == 0) fullBytes else fullBytes + 1
    for (i in firstZeroByte until result.size) result[i] = 0
    return result
}

internal fun bytesToIpv4(bytes: ByteArray): String =
    bytes.joinToString(".") { (it.toInt() and 0xFF).toString() }

internal fun bytesToIpv6(bytes: ByteArray): String {
    val groups = IntArray(8) { i ->
        ((bytes[i * 2].toInt() and 0xFF) shl 8) or (bytes[i * 2 + 1].toInt() and 0xFF)
    }
    var bestStart = -1
    var bestLen = 0
    var i = 0
    while (i < 8) {
        if (groups[i] == 0) {
            var j = i
            while (j < 8 && groups[j] == 0) j++
            val len = j - i
            if (len > bestLen) {
                bestLen = len
                bestStart = i
            }
            i = j
        } else i++
    }
    val sb = StringBuilder()
    if (bestLen < 2) {
        for (k in 0 until 8) {
            if (k > 0) sb.append(':')
            sb.append(groups[k].toString(16))
        }
    } else {
        for (k in 0 until bestStart) {
            if (k > 0) sb.append(':')
            sb.append(groups[k].toString(16))
        }
        sb.append("::")
        for (k in bestStart + bestLen until 8) {
            if (k > bestStart + bestLen) sb.append(':')
            sb.append(groups[k].toString(16))
        }
    }
    return sb.toString()
}
