package golib

import (
	"bytes"
	"context"
	"crypto/tls"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/apernet/hysteria/core/v2/client"
	"github.com/apernet/hysteria/extras/v2/transport/udphop"
	M "github.com/sagernet/sing/common/metadata"
	"golang.org/x/net/dns/dnsmessage"
)

func TestDoHDiagnosticsOmitSecretPathAndQuery(t *testing.T) {
	const pathSecret = "private-doh-path-token"
	const querySecret = "private-doh-query-key"
	rawURL := "https://dns.example:8443/" + pathSecret + "?token=" + querySecret

	cfg, err := parseDNSUpstream(`{"transport":"https","servers":["` + rawURL + `","https://dns.google/dns-query"]}`)
	if err != nil {
		t.Fatal(err)
	}
	up, err := newDNSUpstream(&fakeClient{}, cfg)
	if err != nil {
		t.Fatal(err)
	}
	defer up.close()

	summary := up.summary()
	if strings.Contains(summary, pathSecret) || strings.Contains(summary, querySecret) {
		t.Fatalf("DoH summary leaked secrets: %q", summary)
	}
	if want := "https|https://dns.example:8443, https://dns.google"; summary != want {
		t.Fatalf("DoH summary = %q, want %q", summary, want)
	}

	srv := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusInternalServerError)
	}))
	defer srv.Close()

	_, err = dohExchange(context.Background(), srv.Client(), srv.URL+"/"+pathSecret+"?key="+querySecret, dnsQuery("example.com"))
	if err == nil {
		t.Fatal("expected HTTP 500 error")
	}
	if strings.Contains(err.Error(), pathSecret) || strings.Contains(err.Error(), querySecret) {
		t.Fatalf("DoH error leaked secrets: %v", err)
	}
}

func buildCNAMEAnswer(t *testing.T, query []byte, cname string, ip [4]byte, ttl uint32) []byte {
	t.Helper()
	qname, ok := dnsQuestionName(query)
	if !ok {
		t.Fatal("invalid query")
	}
	name := dnsmessage.MustNewName(qname + ".")
	target := dnsmessage.MustNewName(cname + ".")
	b := dnsmessage.NewBuilder(nil, dnsmessage.Header{
		ID:       binary.BigEndian.Uint16(query[:2]),
		Response: true,
		RCode:    dnsmessage.RCodeSuccess,
	})
	b.EnableCompression()
	if err := b.StartQuestions(); err != nil {
		t.Fatal(err)
	}
	if err := b.Question(dnsmessage.Question{Name: name, Type: dnsmessage.TypeA, Class: dnsmessage.ClassINET}); err != nil {
		t.Fatal(err)
	}
	if err := b.StartAnswers(); err != nil {
		t.Fatal(err)
	}
	if err := b.CNAMEResource(dnsmessage.ResourceHeader{Name: name, Type: dnsmessage.TypeCNAME, Class: dnsmessage.ClassINET, TTL: ttl}, dnsmessage.CNAMEResource{CNAME: target}); err != nil {
		t.Fatal(err)
	}
	if err := b.AResource(dnsmessage.ResourceHeader{Name: target, Type: dnsmessage.TypeA, Class: dnsmessage.ClassINET, TTL: ttl}, dnsmessage.AResource{A: ip}); err != nil {
		t.Fatal(err)
	}
	resp, err := b.Finish()
	if err != nil {
		t.Fatal(err)
	}
	return resp
}

func TestRetiringTUNLateCNAMEKeepsReplacementTCPAndUDPTunneled(t *testing.T) {
	entered, release := make(chan struct{}), make(chan struct{})
	resolver := &stubResolver{name: "old-direct", reply: func(query []byte) ([]byte, error) {
		close(entered)
		<-release
		return buildCNAMEAnswer(t, query, "cdn.example.net", [4]byte{203, 0, 113, 42}, 120), nil
	}}
	old := testHandler(t, resolver)
	oldCtx, cancelOld := context.WithCancel(context.Background())
	defer cancelOld()
	old.dns.lifetime = oldCtx

	query := dnsQuery("removed.example")
	done := make(chan error, 1)
	go func() {
		_, err := old.resolveDNS(oldCtx, old.dns, query, "rule-removed")
		done <- err
	}()

	select {
	case <-entered:
	case <-time.After(time.Second):
		close(release)
		t.Fatal("delayed direct lookup did not start")
	}

	// Simulate rule deletion / TUN replacement before the late CNAME answer returns.
	cancelOld()
	var tcpTunneled, udpTunneled atomic.Int32
	protector := &directTestProtector{allow: true}
	fc := &fakeClient{
		tcp: func(addr string) (net.Conn, error) {
			tcpTunneled.Add(1)
			a, b := net.Pipe()
			_ = b.Close()
			return a, nil
		},
		udp: func() (client.HyUDPConn, error) {
			udpTunneled.Add(1)
			return nil, errors.New("tunneled udp reached")
		},
	}
	next := &tunHandler{
		session:     &Session{protector: protector, dnsCache: old.session.dnsCache},
		client:      fc,
		ipv6Enabled: true,
		dns:         &dnsUpstream{ident: "remote", resolvers: []dnsResolver{&stubResolver{name: "remote"}}},
		domainIPs:   newDomainAddressRegistry(4096),
		directCache: newDNSCache(),
	}

	close(release)
	if err := <-done; err == nil {
		t.Fatal("late CNAME direct answer should be discarded after TUN retirement")
	}

	dest := M.SocksaddrFrom(netip.MustParseAddr("203.0.113.42"), 443)
	if next.domainIPs.hasAnyOwner(dest.Addr, time.Now()) {
		t.Fatal("replacement TUN inherited a lease from retired CNAME answer")
	}

	app, server := net.Pipe()
	_ = app.Close()
	_ = next.newConnection(context.Background(), server, M.Socksaddr{}, dest)
	_ = server.Close()
	if tcpTunneled.Load() != 1 || protector.calls.Load() != 0 {
		t.Fatalf("TCP routed tunneled=%d directBound=%d, want tunneled=1 directBound=0", tcpTunneled.Load(), protector.calls.Load())
	}

	packets := newFakePacketConn()
	_ = packets.Close()
	_ = next.newPacketConnection(context.Background(), packets, M.Socksaddr{}, dest)
	if udpTunneled.Load() != 1 || protector.calls.Load() != 0 {
		t.Fatalf("UDP routed tunneled=%d directBound=%d, want tunneled=1 directBound=0", udpTunneled.Load(), protector.calls.Load())
	}
}

func TestStartTUNSetupFailuresLeaveNoRetainedState(t *testing.T) {
	s, err := NewSession(`{"server":"127.0.0.1:443","lazy":true}`, "", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()

	cases := []struct {
		name      string
		fd        int32
		inet4     string
		inet6     string
		ipv6Mode  string
		dnsJSON   string
		directDNS string
	}{
		{"bad inet4", -1, "not-a-cidr", "fdfe:dcba:9876::1/126", "enabled", "", ""},
		{"bad inet6", -1, "172.19.0.1/30", "not-a-cidr", "enabled", "", ""},
		{"bad remote dns", -1, "172.19.0.1/30", "fdfe:dcba:9876::1/126", "enabled", "{bad", ""},
		{"bad direct dns", -1, "172.19.0.1/30", "fdfe:dcba:9876::1/126", "enabled", "", "{bad"},
		{"bad ipv6 mode", -1, "172.19.0.1/30", "fdfe:dcba:9876::1/126", "invalid", "", ""},
		{"invalid fd", -1, "172.19.0.1/30", "fdfe:dcba:9876::1/126", "enabled", "", ""},
	}
	for _, tc := range cases {
		if err := s.StartTUN(tc.fd, 1500, tc.inet4, tc.inet6, tc.ipv6Mode, tc.dnsJSON, tc.directDNS); err == nil {
			t.Errorf("%s: expected error", tc.name)
		}
		if s.tun != nil {
			t.Fatalf("%s: StartTUN failure retained s.tun", tc.name)
		}
	}
}

func TestSetDNSCacheDisabledBeforeStartTUNAppliesToRemoteAndDirectCaches(t *testing.T) {
	s, err := NewSession(`{"server":"127.0.0.1:443","lazy":true}`, "", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()

	s.SetDNSCacheEnabled(false)
	remoteStub := &stubResolver{name: "remote", reply: echoAnswer([4]byte{198, 51, 100, 1})}
	directStub := &stubResolver{name: "direct", reply: echoAnswer([4]byte{203, 0, 113, 1})}
	directCache := newDNSCache()
	directCache.setEnabled(s.dnsCache.isEnabled())
	s.tun = &activeTUN{directCache: directCache}

	h := &tunHandler{
		session:     s,
		client:      &fakeClient{},
		ipv6Enabled: true,
		dns:         &dnsUpstream{ident: "remote", resolvers: []dnsResolver{remoteStub}},
		directDNS:   &dnsUpstream{ident: "direct", resolvers: []dnsResolver{directStub}},
		domainIPs:   newDomainAddressRegistry(64),
		directCache: directCache,
	}

	remoteQuery := dnsQuery("remote-cold.test")
	directQuery := dnsQuery("direct-cold.test")
	for range 2 {
		if _, err := h.resolveDNS(context.Background(), h.dns, remoteQuery, ""); err != nil {
			t.Fatal(err)
		}
		if _, err := h.resolveDNS(context.Background(), h.directDNS, directQuery, "rule-1"); err != nil {
			t.Fatal(err)
		}
	}
	if remoteStub.calls.Load() != 2 || directStub.calls.Load() != 2 {
		t.Fatalf("with cache disabled: remote=%d direct=%d, want 2 and 2", remoteStub.calls.Load(), directStub.calls.Load())
	}

	s.SetDNSCacheEnabled(true)
	for range 2 {
		if _, err := h.resolveDNS(context.Background(), h.dns, remoteQuery, ""); err != nil {
			t.Fatal(err)
		}
		if _, err := h.resolveDNS(context.Background(), h.directDNS, directQuery, "rule-1"); err != nil {
			t.Fatal(err)
		}
	}
	if remoteStub.calls.Load() != 3 || directStub.calls.Load() != 3 {
		t.Fatalf("after enabling cache: remote=%d direct=%d, want 3 and 3", remoteStub.calls.Load(), directStub.calls.Load())
	}
	s.tun = nil
}

func TestBuildCoreConfigDefaultSNIDerivation(t *testing.T) {
	session := &Session{}
	udpAddr := &net.UDPAddr{IP: net.ParseIP("198.51.100.1"), Port: 443}
	hopAddr := &udphop.UDPHopAddr{IP: net.ParseIP("198.51.100.1"), Ports: []uint16{443, 444}, PortStr: "443-444"}

	cases := []struct {
		name    string
		cfg     clientConfig
		addr    net.Addr
		wantSNI string
	}{
		{"hostname default", clientConfig{Server: "vpn.example:443"}, udpAddr, "vpn.example"},
		{"ipv4 default", clientConfig{Server: "198.51.100.1:443"}, udpAddr, "198.51.100.1"},
		{"ipv6 strips zone", clientConfig{Server: "[fe80::1%wlan0]:443"}, udpAddr, "fe80::1"},
		{"port hopping default", clientConfig{Server: "hop.example:443-444"}, hopAddr, "hop.example"},
		{"explicit sni override", clientConfig{Server: "vpn.example:443", TLSSni: "override.example"}, udpAddr, "override.example"},
	}
	for _, tc := range cases {
		core, err := buildCoreConfig(&tc.cfg, tc.addr, session)
		if err != nil {
			t.Fatalf("%s: %v", tc.name, err)
		}
		if core.TLSConfig.ServerName != tc.wantSNI {
			t.Errorf("%s: ServerName = %q, want %q", tc.name, core.TLSConfig.ServerName, tc.wantSNI)
		}
		if core.TLSConfig.InsecureSkipVerify {
			t.Errorf("%s: InsecureSkipVerify unexpectedly enabled", tc.name)
		}
	}
}

func TestInvalidConfigOpensZeroProtectedSockets(t *testing.T) {
	protector := &directTestProtector{allow: true}
	for _, raw := range []string{
		`{"server":"127.0.0.1:70000"}`,
		`{"server":"127.0.0.1:443,0"}`,
		`{"server":"127.0.0.1:443-444","hop_interval":1}`,
		`{"server":"127.0.0.1:443-444","min_hop_interval":5}`,
		`{"server":"127.0.0.1:443-444","min_hop_interval":30,"max_hop_interval":10}`,
		`{"server":"127.0.0.1:443","obfs_type":"salamander","obfs_password":"abc"}`,
		`{"server":"127.0.0.1:443","obfs_type":"gecko","obfs_password":"abc"}`,
		`{"server":"127.0.0.1:443","tls_pin_sha256":"abcd"}`,
		`{"server":"realm://tok@realm.example/room","hop_interval":1}`,
	} {
		s, err := NewSession(raw, "", protector, nil)
		if err == nil {
			_ = s.Close()
			t.Errorf("NewSession accepted invalid config: %s", raw)
		}
	}
	if protector.calls.Load() != 0 {
		t.Fatalf("invalid configs opened %d protected sockets, want 0", protector.calls.Load())
	}
}

func TestDNSValidationPreservesNODATAAndRejectsMismatchedDoHAndDoQ(t *testing.T) {
	// 1. NODATA (RCODE=0, 0 answers) is preserved without creating leases.
	nodataResolver := &stubResolver{name: "nodata", reply: func(q []byte) ([]byte, error) {
		return buildNoData(q), nil
	}}
	h := testHandler(t, nodataResolver)
	q := dnsQuery("nodata.example")
	resp, err := h.resolveDNS(context.Background(), h.dns, q, "rule-nodata")
	if err != nil {
		t.Fatalf("NODATA returned error: %v", err)
	}
	if len(resp) < dnsHeaderLen || resp[3]&15 != 0 || binary.BigEndian.Uint16(resp[6:8]) != 0 {
		t.Fatalf("unexpected NODATA reply: %x", resp)
	}
	if h.domainIPs.count != 0 {
		t.Fatal("NODATA created a route lease")
	}

	// 2. Mismatched question and invalid response flags are rejected directly by DoH.
	badDoH := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		wrong := dnsResponseFor(dnsQuery("other.example"), 60, [4]byte{1, 2, 3, 4})
		wrong[0], wrong[1] = 0, 0
		w.Header().Set("Content-Type", dohContentType)
		_, _ = w.Write(wrong)
	}))
	defer badDoH.Close()
	if _, err := dohExchange(context.Background(), badDoH.Client(), badDoH.URL+"/dns-query", q); !errors.Is(err, errDNSMalformed) {
		t.Fatalf("DoH mismatched question err = %v, want errDNSMalformed", err)
	}

	// 3. Mismatched question is rejected directly by DoQ.
	badDoQ := newDoQServerWith(t, func(_ []byte) []byte {
		wrong := dnsResponseFor(dnsQuery("other.example"), 60, [4]byte{1, 2, 3, 4})
		wrong[0], wrong[1] = 0, 0
		return wrong
	})
	fc, _ := badDoQ.client(t)
	doq := newDoQResolver(fc, badDoQ.server(), &tls.Config{RootCAs: badDoQ.pool})
	defer doq.close()
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	if _, err := doq.exchange(ctx, q); !errors.Is(err, errDNSMalformed) {
		t.Fatalf("DoQ mismatched question err = %v, want errDNSMalformed", err)
	}

	// 4. Non-53 TCP and UDP traffic to BOTH IPv4 and IPv6 local resolver addresses is refused.
	h.dns.listen = []netip.Addr{
		netip.MustParseAddr("172.19.0.2"),
		netip.MustParseAddr("fdfe:dcba:9876::2"),
	}
	for _, addr := range h.dns.listen {
		dest := M.SocksaddrFrom(addr, 8080)
		app, server := net.Pipe()
		_ = app.Close()
		if err := h.newConnection(context.Background(), server, M.Socksaddr{}, dest); err == nil {
			t.Errorf("TCP to local resolver %s was not refused", dest)
		}
		_ = server.Close()

		pc := newFakePacketConn()
		_ = pc.Close()
		if err := h.newPacketConnection(context.Background(), pc, M.Socksaddr{}, dest); err == nil {
			t.Errorf("UDP to local resolver %s was not refused", dest)
		}
	}
}

func TestDomainAddressRegistrySharedIPConflictingOwnersAnd4096Limit(t *testing.T) {
	now := time.Unix(1_000, 0)
	r := newDomainAddressRegistry(4096)
	shared := netip.MustParseAddr("203.0.113.50")

	// Zero TTL clamps to minimumDomainRouteLease (30s).
	if !r.admit("rule-a", []netip.Addr{shared}, 0, now) {
		t.Fatal("admit rule-a failed")
	}
	if !r.hasRule("rule-a", shared, now.Add(29*time.Second)) {
		t.Fatal("zero TTL did not clamp to 30s minimum")
	}
	if r.hasRule("rule-a", shared, now.Add(30*time.Second)) {
		t.Fatal("zero TTL lease did not expire at 30s")
	}

	// Two rules sharing the same address keep the route active until all expire,
	// unless a remote observation temporarily prefers the tunnel.
	if !r.admit("rule-a", []netip.Addr{shared}, time.Minute, now) ||
		!r.admit("rule-b", []netip.Addr{shared}, 2*time.Minute, now) {
		t.Fatal("shared IP admission failed")
	}
	if !r.hasAnyOwner(shared, now.Add(90*time.Second)) {
		t.Fatal("rule-b should still own shared IP at 90s")
	}
	r.observeRemote([]netip.Addr{shared}, 45*time.Second, now)
	if r.hasAnyOwner(shared, now.Add(10*time.Second)) {
		t.Fatal("remote observation should override direct route for shared IP")
	}
	if !r.hasAnyOwner(shared, now.Add(50*time.Second)) {
		t.Fatal("direct route should resume after remote observation expires")
	}

	// Fill up to the 4096-entry limit and confirm the 4097th entry is rejected.
	rFull := newDomainAddressRegistry(4096)
	for i := range 4096 {
		ip := netip.AddrFrom4([4]byte{198, 18, byte(i >> 8), byte(i)})
		if !rFull.admit("bulk", []netip.Addr{ip}, time.Minute, now) {
			t.Fatalf("failed admitting entry %d", i)
		}
	}
	overflow := netip.AddrFrom4([4]byte{198, 19, 0, 1})
	if rFull.admit("bulk", []netip.Addr{overflow}, time.Minute, now) {
		t.Fatal("registry accepted 4097th live entry")
	}
	// Once expired, pruning makes room again.
	if !rFull.admit("bulk", []netip.Addr{overflow}, time.Minute, now.Add(2*time.Minute)) {
		t.Fatal("registry did not prune expired entries at capacity")
	}
}

func TestRelayTCPHalfCloseAllowsResponseAfterClientEOF(t *testing.T) {
	// Real loopback TCP sockets support CloseWrite() half-close semantics.
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer ln.Close()

	// Remote server reads until EOF before writing its reply.
	serverErr := make(chan error, 1)
	go func() {
		conn, err := ln.Accept()
		if err != nil {
			serverErr <- err
			return
		}
		defer conn.Close()
		req, err := io.ReadAll(conn)
		if err != nil {
			serverErr <- err
			return
		}
		_, err = conn.Write(append([]byte("reply:"), req...))
		serverErr <- err
	}()

	appLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer appLn.Close()

	var wg sync.WaitGroup
	wg.Add(1)
	go func() {
		defer wg.Done()
		appSide, err := appLn.Accept()
		if err != nil {
			return
		}
		defer appSide.Close()
		remoteSide, err := net.Dial("tcp", ln.Addr().String())
		if err != nil {
			return
		}
		defer remoteSide.Close()
		relayTCP(context.Background(), appSide, remoteSide, appSide, remoteSide)
	}()

	clientConn, err := net.DialTCP("tcp", nil, appLn.Addr().(*net.TCPAddr))
	if err != nil {
		t.Fatal(err)
	}
	defer clientConn.Close()
	if _, err := clientConn.Write([]byte("hello")); err != nil {
		t.Fatal(err)
	}
	if err := clientConn.CloseWrite(); err != nil {
		t.Fatal(err)
	}
	got, err := io.ReadAll(clientConn)
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, []byte("reply:hello")) {
		t.Fatalf("got %q, want %q", got, "reply:hello")
	}
	if err := <-serverErr; err != nil {
		t.Fatal(err)
	}
	wg.Wait()
}

func TestRateLimiterNeverExceedsMaxKeys(t *testing.T) {
	limiter := newRateLimiter(time.Minute)
	allowed := 0
	for i := range rateLimiterMaxKeys * 2 {
		if limiter.allow(fmt.Sprintf("key-%d", i)) {
			allowed++
		}
	}
	if allowed != rateLimiterMaxKeys {
		t.Fatalf("allowed = %d, want %d", allowed, rateLimiterMaxKeys)
	}
	if len(limiter.last) > rateLimiterMaxKeys {
		t.Fatalf("stored keys = %d, exceeds cap %d", len(limiter.last), rateLimiterMaxKeys)
	}
}
