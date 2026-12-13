package ru.shapovalov.bedlam.core.routing.domain.model

enum class DnsMode {
    System,
    AdGuard,
    Cloudflare,
    CloudflareFamily,
    CloudflareSecurity,
    Google,
    OpenDns,
    Quad9,
    Custom,
}
