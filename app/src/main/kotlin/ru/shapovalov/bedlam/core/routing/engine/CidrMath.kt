package ru.shapovalov.bedlam.core.routing.engine

import ru.shapovalov.bedlam.core.routing.domain.model.Cidr

object CidrMath {

    fun coalesce(cidrs: List<Cidr>): List<Cidr> {
        var v4 = PrefixSet.EMPTY_V4
        var v6 = PrefixSet.EMPTY_V6
        for (c in cidrs) {
            when (c) {
                is Cidr.V4 -> v4 = v4.add(c)
                is Cidr.V6 -> v6 = v6.add(c)
            }
        }
        if (v4.isEmpty && v6.isEmpty) return emptyList()
        val out = ArrayList<Cidr>(v4.size + v6.size)
        v4.collectInto(out)
        v6.collectInto(out)
        return out
    }

    fun subtract(base: List<Cidr>, exclude: List<Cidr>): List<Cidr> {
        var v4 = PrefixSet.EMPTY_V4
        var v6 = PrefixSet.EMPTY_V6
        for (c in base) {
            when (c) {
                is Cidr.V4 -> v4 = v4.add(c)
                is Cidr.V6 -> v6 = v6.add(c)
            }
        }
        if (v4.isEmpty && v6.isEmpty) return emptyList()
        for (e in exclude) {
            when (e) {
                is Cidr.V4 -> if (!v4.isEmpty) v4 = v4.remove(e)
                is Cidr.V6 -> if (!v6.isEmpty) v6 = v6.remove(e)
            }
        }
        if (v4.isEmpty && v6.isEmpty) return emptyList()
        val out = ArrayList<Cidr>(v4.size + v6.size)
        v4.collectInto(out)
        v6.collectInto(out)
        return out
    }

    fun contains(outer: Cidr, inner: Cidr): Boolean {
        if (outer::class != inner::class) return false
        if (outer.prefixLength > inner.prefixLength) return false
        return commonPrefixBits(outer.networkBytes, inner.networkBytes) >= outer.prefixLength
    }

    fun overlaps(a: Cidr, b: Cidr): Boolean {
        if (a::class != b::class) return false
        val shorter = minOf(a.prefixLength, b.prefixLength)
        return commonPrefixBits(a.networkBytes, b.networkBytes) >= shorter
    }

    /**
     * Persistent binary prefix trie maintaining exact coalesced CIDR counts in O(1)
     * and supporting O(W) per-prefix union/subtraction (W = 32 for IPv4, 128 for IPv6).
     */
    internal class PrefixSet private constructor(
        private val byteCount: Int,
        private val root: Node?,
    ) {
        val size: Int get() = root?.leafCount ?: 0
        val isEmpty: Boolean get() = root == null

        fun add(cidr: Cidr): PrefixSet {
            require(cidr.byteCount == byteCount) { "Family mismatch: expected $byteCount bytes" }
            val next = insert(root, cidr.networkBytes, cidr.prefixLength, 0)
            return if (next === root) this else PrefixSet(byteCount, next)
        }

        fun addAll(cidrs: Iterable<Cidr>): PrefixSet {
            var cur = root
            for (c in cidrs) {
                require(c.byteCount == byteCount) { "Family mismatch: expected $byteCount bytes" }
                cur = insert(cur, c.networkBytes, c.prefixLength, 0)
            }
            return if (cur === root) this else PrefixSet(byteCount, cur)
        }

        fun remove(cidr: Cidr): PrefixSet {
            require(cidr.byteCount == byteCount) { "Family mismatch: expected $byteCount bytes" }
            if (root == null) return this
            val next = delete(root, cidr.networkBytes, cidr.prefixLength, 0)
            return if (next === root) this else PrefixSet(byteCount, next)
        }

        fun removeAll(cidrs: Iterable<Cidr>): PrefixSet {
            var cur = root ?: return this
            for (c in cidrs) {
                require(c.byteCount == byteCount) { "Family mismatch: expected $byteCount bytes" }
                cur = delete(cur, c.networkBytes, c.prefixLength, 0) ?: return PrefixSet(byteCount, null)
            }
            return if (cur === root) this else PrefixSet(byteCount, cur)
        }

        fun toListV4(): List<Cidr.V4> {
            require(byteCount == 4) { "Not an IPv4 PrefixSet" }
            if (root == null) return emptyList()
            val out = ArrayList<Cidr.V4>(size)
            collectV4(root, ByteArray(4), 0, out)
            return out
        }

        fun toListV6(): List<Cidr.V6> {
            require(byteCount == 16) { "Not an IPv6 PrefixSet" }
            if (root == null) return emptyList()
            val out = ArrayList<Cidr.V6>(size)
            collectV6(root, ByteArray(16), 0, out)
            return out
        }

        fun collectInto(out: MutableList<Cidr>) {
            val node = root ?: return
            if (byteCount == 4) {
                collectV4(node, ByteArray(4), 0, out)
            } else {
                collectV6(node, ByteArray(16), 0, out)
            }
        }

        companion object {
            val EMPTY_V4 = PrefixSet(4, null)
            val EMPTY_V6 = PrefixSet(16, null)

            private val FULL = Node(left = null, right = null, full = true, leafCount = 1)

            private fun insert(node: Node?, bytes: ByteArray, prefixLength: Int, depth: Int): Node {
                if (node != null && node.full) return FULL
                if (depth == prefixLength) return FULL
                val bit = bitAt(bytes, depth)
                val nextLeft = if (bit == 0) insert(node?.left, bytes, prefixLength, depth + 1) else node?.left
                val nextRight = if (bit == 1) insert(node?.right, bytes, prefixLength, depth + 1) else node?.right
                if (nextLeft?.full == true && nextRight?.full == true) return FULL
                if (node != null && nextLeft === node.left && nextRight === node.right) return node
                return Node(nextLeft, nextRight, full = false)
            }

            private fun delete(node: Node?, bytes: ByteArray, prefixLength: Int, depth: Int): Node? {
                if (node == null) return null
                if (depth == prefixLength) return null
                val curLeft = if (node.full) FULL else node.left
                val curRight = if (node.full) FULL else node.right
                val bit = bitAt(bytes, depth)
                val nextLeft = if (bit == 0) delete(curLeft, bytes, prefixLength, depth + 1) else curLeft
                val nextRight = if (bit == 1) delete(curRight, bytes, prefixLength, depth + 1) else curRight
                if (nextLeft == null && nextRight == null) return null
                if (!node.full && nextLeft === node.left && nextRight === node.right) return node
                return Node(nextLeft, nextRight, full = false)
            }

            private fun bitAt(bytes: ByteArray, bitIndex: Int): Int =
                (bytes[bitIndex ushr 3].toInt() ushr (7 - (bitIndex and 7))) and 1

            private fun collectV4(
                node: Node?,
                path: ByteArray,
                depth: Int,
                out: MutableList<in Cidr.V4>,
            ) {
                if (node == null) return
                if (node.full) {
                    out.add(Cidr.V4(path.copyOf(), depth))
                    return
                }
                collectV4(node.left, path, depth + 1, out)
                if (node.right != null) {
                    val byteIdx = depth ushr 3
                    val bitMask = 1 shl (7 - (depth and 7))
                    path[byteIdx] = (path[byteIdx].toInt() or bitMask).toByte()
                    collectV4(node.right, path, depth + 1, out)
                    path[byteIdx] = (path[byteIdx].toInt() and bitMask.inv()).toByte()
                }
            }

            private fun collectV6(
                node: Node?,
                path: ByteArray,
                depth: Int,
                out: MutableList<in Cidr.V6>,
            ) {
                if (node == null) return
                if (node.full) {
                    out.add(Cidr.V6(path.copyOf(), depth))
                    return
                }
                collectV6(node.left, path, depth + 1, out)
                if (node.right != null) {
                    val byteIdx = depth ushr 3
                    val bitMask = 1 shl (7 - (depth and 7))
                    path[byteIdx] = (path[byteIdx].toInt() or bitMask).toByte()
                    collectV6(node.right, path, depth + 1, out)
                    path[byteIdx] = (path[byteIdx].toInt() and bitMask.inv()).toByte()
                }
            }
        }

        private class Node(
            val left: Node?,
            val right: Node?,
            val full: Boolean,
            val leafCount: Int = if (full) 1 else (left?.leafCount ?: 0) + (right?.leafCount ?: 0),
        )
    }

    private fun commonPrefixBits(a: ByteArray, b: ByteArray): Int {
        val n = minOf(a.size, b.size)
        var bits = 0
        for (i in 0 until n) {
            val ai = a[i].toInt() and 0xFF
            val bi = b[i].toInt() and 0xFF
            if (ai == bi) {
                bits += 8
                continue
            }
            val xor = ai xor bi
            bits += Integer.numberOfLeadingZeros(xor) - 24
            return bits
        }
        return bits
    }
}
