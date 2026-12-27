# Bedlam

Hysteria 2 Android client, built directly on the protocol core.

Bedlam runs the upstream [Hysteria 2](https://github.com/apernet/hysteria) core (the same Go implementation as the official client) and drives it from Kotlin. There is no bundled `hysteria` binary and no local SOCKS5 or HTTP proxy in front of it. Traffic enters a TUN interface, passes through an in-process userspace network stack, and leaves over QUIC. Apps use Android's VPN interface within the current user or profile, according to the routing settings; Bedlam exposes no proxy port.

Bedlam publishes signed per-ABI (arm64-v8a, armeabi-v7a, x86_64) and universal APKs on GitHub.

## What it does

- The full Hysteria 2 configuration: authentication, TLS (custom SNI, custom CA, certificate pinning, mutual TLS, ECH), Salamander and Gecko obfuscation, QUIC window and timeout tuning, BBR and Brutal congestion control, bandwidth limits, fast open, lazy mode, and port hopping with configurable intervals.
- Realm rendezvous mode: give a `realm://` address to reach a peer behind NAT through STUN and UDP hole punching. You do not need a public IP or port forwarding.
- A real TUN device on a gVisor userspace stack that carries both TCP and UDP, with configurable Remote and Direct DNS providers.
- Import from `hysteria2://` and `hy2://` links or a profile JSON, from the clipboard or straight from a link tapped in another app.
- Per-app allow and block lists, rule-based split tunnelling (CIDR, ASN, and exact domain rules), and an offline route checker.
- A Session screen with your public IP, ASN, approximate location on an offline vector map, and an optional Cloudflare speed test. Tap the eye to hide addresses, location and profile details on this screen. The mask stays on when you rotate or revisit Session in the same dashboard.
- A live log viewer with level filters. Each export starts with the visible entries and public addresses hidden. Check the preview before sharing because site names, ports and local addresses can remain visible.
- Reconnects on its own: QUIC keep-alive, a watchdog that probes a stalled tunnel and re-resolves the server address, and an immediate re-dial when the network switches between Wi-Fi and mobile.
- A Quick Settings tile, always-on VPN support, and a foreground service that holds up under aggressive battery management.
- In Settings → Appearance, choose System, Light or Dark and enable dynamic colors on Android 12 or later. Rose and Seasonal details are on by default. You can switch to Classic or turn off the winter effects independently.
- With Seasonal details on, snow drifts across the dashboard behind the controls and fireworks appear when connected. Both button styles stay frosted as they change shape. Tap the preview in Appearance to try the animation without starting a VPN connection. The same setting adds twinkling lights to About.
- In-app updates from GitHub releases. Bedlam offers a new version on launch with its release notes, shows download progress, and installs the APK that matches the device ABI.

The UI is Jetpack Compose and Material 3 over a unidirectional architecture. It makes no analytics or tracking calls. Network requests cover the tunnel, HTTPS latency tests, the route sources you add, Session IP lookups (`ipapi.co` and `ipify.org`), optional speed tests (`speed.cloudflare.com`), and the release check against GitHub.

The connection watchdog can send a `cloudflare.com` DNS query to `1.1.1.1:53` over the tunnel to check the connection. Resolver timeouts alone leave active streams running.

## Latency

**Connected** means the Hysteria server accepted the connection and the Android VPN interface is ready. The timer shows when the separate HTTPS test is running or has failed. If the test detects that the active QUIC connection closed, Bedlam reconnects. A timeout at the test site alone leaves the tunnel running.

The profile value measures a fresh HTTPS request to `https://cp.cloudflare.com/generate_204` through that profile's authenticated tunnel. It includes remote TCP/TLS setup and the response, but excludes initial Hysteria authentication. Bedlam tests the active profile on connection and reconnection. Test all runs up to three checks at once. Inactive profiles and profiles with Fast Open disabled use temporary clients without opening a local proxy.

QUIC Auto uses a 30-second maximum idle timeout and a 10-second keep-alive period. Explicit profile values are preserved; QUIC negotiates the effective idle timeout with the server.

## Routing

Routing is rule based. CIDR ranges and autonomous systems (expanded to announced prefixes from RIPEstat) create IP routes. An enabled domain rule matches the exact name when choosing Direct DNS, then gives its validated A/AAAA addresses temporary protected TCP/UDP routes inside Bedlam. Other captured apps or names can use the same direct route if they connect to the same IP while it is active. When Bedlam also observes a Remote DNS answer for that IP, it temporarily prefers the tunnel. If the list of Remote DNS answers fills up, Bedlam temporarily tunnels traffic that would otherwise use direct domain routes until the untracked answers expire. The Routing checker previews saved policy. Its result can differ from live traffic on shared addresses. Unmatched names use Remote DNS. Apps excluded from the VPN use Android's DNS. You can tunnel IPv6, block it, or leave it outside the VPN.

Remote DNS goes through the tunnel to AdGuard, Cloudflare (standard, Family, Security), Google, OpenDNS, Quad9, custom servers, or your network's resolvers. Built-in presets support UDP, TCP, DNS over TLS, and DNS over HTTPS; Custom mode additionally supports DNS over QUIC and DNS over HTTP/3. AdGuard's preset uses its ad, tracker and phishing filtering service; this is DNS filtering, not a full content blocker.

For a local resolver, use Direct DNS. Custom Remote DNS requires a non-local resolver. Older configurations with no usable remote endpoint fall back to Cloudflare. Previously saved local UDP or TCP servers on port 53 may also appear in Android’s DNS list.

Direct DNS goes outside the tunnel on the selected physical network. It resolves the Hysteria server hostname and answers enabled direct-domain rules. A server entered as an IP needs no lookup, so the VPN can connect even if Direct DNS is blocked. On reconnect, Bedlam can reuse the last known server IP from the same session if a fresh lookup fails.

Choose System, AdGuard, Cloudflare (standard, Family, Security), Google, OpenDNS, Quad9 or Custom with UDP, TCP, TLS or HTTPS as supported by that provider. Encrypted presets include bootstrap IP addresses so they work without resolving their own hostname first. Custom encrypted hostnames require explicit bootstrap IPs. Bedlam verifies the certificate and hostname. If an encrypted Direct DNS lookup fails, Bedlam does not retry it over plaintext or switch to Android's resolvers.

In IPv6 **Bypass only** mode, IPv6 address queries also use Direct DNS. With System, UDP or TCP, the local network can see those names. Choosing Direct DNS over TLS or HTTPS encrypts them between the device and that provider; the provider still sees the queries. Apps excluded from the VPN use their own Android DNS path.

Captured TCP connections owned by Android's system HTTP proxy are blocked. This prevents another app or user profile from using that proxy to borrow Bedlam's VPN connection. Android PAC/system-proxy traffic inside the VPN is therefore unsupported. This does not change deliberately excluded apps or direct routes, whose traffic remains outside the tunnel.

DNS response caching is enabled by default. Turn it off in Routing settings to disable response reuse and storage while keeping active tunnel connections and routing state.

You can set the tunnel MTU from 1280 to 9000 bytes. Auto uses 1500. 1280 is the minimum link MTU of IPv6. The interface always holds an IPv6 address, so `VpnService.Builder.establish` refuses a smaller value.

GeoIP is deliberately out of scope. Bedlam bundles no `geoip.dat` or `.mmdb`, and matches no country or category. That kind of routing belongs to a general-purpose engine like sing-box, which has a rule-matching layer and bundled geo databases. Bedlam is a focused tunnel, and keeps its routing explicit by design.

## Building

You need Go, gomobile and gobind, the Android NDK, and the submodule checked out (`git submodule update --init --recursive`). Releases use the Go and NDK versions in `.github/toolchain.env`, and gomobile and gobind at the `golang.org/x/mobile` version that `hysteria/golib/go.mod` selects:

```sh
v=$(cd hysteria/golib && go list -m -f '{{.Version}}' golang.org/x/mobile)
go install golang.org/x/mobile/cmd/gomobile@$v golang.org/x/mobile/cmd/gobind@$v
```

Install the pinned NDK version from `.github/toolchain.env` under `$ANDROID_HOME/ndk/` (or point `ANDROID_NDK_HOME` at it). After that, `./gradlew assembleDebug` builds everything, Go core included.

Bedlam vendors the Hysteria 2.14.1 core at a pinned commit and uses sing-tun 0.9.6. `./gradlew :hysteria:updateHysteriaCore` moves the core submodule to upstream's latest. Run it deliberately and review the diff. CI accepts only a core commit that carries upstream release tags. If upstream's latest commit has none, check out the release tag in `hysteria/upstream` instead. Then set `HYSTERIA_CORE_COMMIT` and `HYSTERIA_CORE_TAGS` in `.github/toolchain.env` to that commit and its tags, for example `app/v2.14.1 core/v2.14.1 extras/v2.14.1`. Stage the new submodule pointer before rebuilding because Gradle syncs the checkout to the Git index.

## License

GPL-3.0-or-later. Bedlam links GPL-licensed components (sing-tun) and ships under the same terms.
