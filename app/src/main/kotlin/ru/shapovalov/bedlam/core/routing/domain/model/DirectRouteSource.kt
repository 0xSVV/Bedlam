package ru.shapovalov.bedlam.core.routing.domain.model

sealed interface DirectRouteSource {
    val id: String
    val comment: String
    val enabled: Boolean
    val orderIndex: Int

    fun label(): String
    fun dedupeKey(): String

    data class Cidr(
        override val id: String,
        val cidr: ru.shapovalov.bedlam.core.routing.domain.model.Cidr,
        override val comment: String,
        override val enabled: Boolean,
        override val orderIndex: Int,
    ) : DirectRouteSource {
        override fun label(): String = cidr.asString()
        override fun dedupeKey(): String = "cidr:${cidr.asString()}"
    }

    data class Asn(
        override val id: String,
        val asn: Int,
        override val comment: String,
        override val enabled: Boolean,
        override val orderIndex: Int,
    ) : DirectRouteSource {
        override fun label(): String = "AS$asn"
        override fun dedupeKey(): String = "asn:$asn"
    }

    data class Domain(
        override val id: String,
        val hostname: String,
        override val comment: String,
        override val enabled: Boolean,
        override val orderIndex: Int,
    ) : DirectRouteSource {
        override fun label(): String = hostname
        override fun dedupeKey(): String = "domain:${hostname.trim().removeSuffix(".").lowercase()}"

        companion object {
            /**
             * Normalizes and validates a domain name to match Go `normalizeDNSName`
             * (`hysteria/golib/dns_policy.go`), rejecting URLs, wildcards, IPs, and invalid labels.
             */
            fun normalizeOrNull(raw: String): String? {
                val trimmed = raw.trim().removeSuffix(".")
                if (trimmed.isEmpty() || trimmed.length > 253) return null
                if (trimmed.any { it.isWhitespace() || it == '/' || it == ':' || it == '*' }) return null
                val ascii = try {
                    java.net.IDN.toASCII(trimmed.lowercase(), java.net.IDN.USE_STD3_ASCII_RULES)
                } catch (_: IllegalArgumentException) {
                    return null
                }.removeSuffix(".").lowercase()
                if (ascii.isEmpty() || ascii.length > 253) return null
                val labels = ascii.split('.')
                if (labels.size < 2) return null
                if (labels.all { label -> label.all { it.isDigit() } }) return null
                val validLabels = labels.all { label ->
                    label.isNotEmpty() &&
                        label.length <= 63 &&
                        !label.startsWith('-') &&
                        !label.endsWith('-') &&
                        label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
                }
                return if (validLabels) ascii else null
            }
        }
    }
}
