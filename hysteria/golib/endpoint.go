package golib

import (
	"net"
	"net/url"
	"strings"
)

// endpointLabel is for diagnostics. A URL may carry a credential anywhere
// outside its scheme and authority, including its DNS path or Realm userinfo.
func endpointLabel(raw string) string {
	u, err := url.Parse(raw)
	if err != nil || u.Hostname() == "" {
		return "[endpoint]"
	}
	switch u.Scheme {
	case "realm", "realm+http", "http", "https":
		return u.Scheme + "://" + u.Host
	default:
		return "[endpoint]"
	}
}

func serverLabel(server string) string {
	if strings.Contains(server, "://") {
		return endpointLabel(server)
	}
	host, port, err := net.SplitHostPort(server)
	if err != nil || host == "" {
		return "[server]"
	}
	return net.JoinHostPort(host, port)
}

// Plain DNS endpoints are limited to host and port. URL endpoints keep their
// full cache identity and use this label independently whenever logged.
func dnsEndpointLabel(raw string) string {
	if strings.Contains(raw, "://") {
		return endpointLabel(raw)
	}
	return raw
}

func dnsResolverLabel(id string) string {
	transport, servers, ok := strings.Cut(id, "|")
	if !ok {
		return dnsEndpointLabel(id)
	}
	return transport + "|" + dnsEndpointLabel(servers)
}
