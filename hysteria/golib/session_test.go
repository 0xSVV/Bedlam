package golib

import (
	"context"
	"errors"
	"net"
	"strings"
	"testing"
	"time"
)

func sessionWithCachedAnswer(t *testing.T) (*Session, *stubResolver, []byte, net.PacketConn) {
	t.Helper()
	conn, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = conn.Close() })
	s := &Session{
		activeConns: map[net.PacketConn]struct{}{conn: {}},
		dnsCache:    newDNSCache(),
	}
	r := &stubResolver{name: "stub", reply: echoAnswer([4]byte{1, 2, 3, 4})}
	q := dnsQuery("example.com")
	if _, err := s.dnsCache.resolve(context.Background(), r, q, nil); err != nil {
		t.Fatal(err)
	}
	if s.dnsCache.tryCached(r, q) == nil {
		t.Fatal("the answer was not cached")
	}
	return s, r, q, conn
}

func assertClosed(t *testing.T, conn net.PacketConn) {
	t.Helper()
	_ = conn.SetReadDeadline(time.Now())
	if _, _, err := conn.ReadFrom(make([]byte, 1)); !errors.Is(err, net.ErrClosed) {
		t.Errorf("active connection read err = %v, want net.ErrClosed", err)
	}
}

func TestResetConnectionsKeepingDNSCache_keepsCachedAnswers(t *testing.T) {
	s, r, q, conn := sessionWithCachedAnswer(t)

	s.ResetConnectionsKeepingDNSCache()

	if s.dnsCache.tryCached(r, q) == nil {
		t.Error("a network change dropped the cached answer")
	}
	assertClosed(t, conn)
}

func TestResetConnections_clearsCachedAnswers(t *testing.T) {
	s, r, q, conn := sessionWithCachedAnswer(t)

	s.ResetConnections()

	if s.dnsCache.tryCached(r, q) != nil {
		t.Error("a user reset kept the cached answer")
	}
	assertClosed(t, conn)
}

type delayedProtect struct {
	entered chan struct{}
	release chan struct{}
}

func (p *delayedProtect) Protect(int32) bool {
	close(p.entered)
	<-p.release
	return true
}

func (*delayedProtect) BindAndProtect(int32) bool { return true }

func TestCancelPreparedSessionDuringSocketSetup(t *testing.T) {
	protector := &delayedProtect{entered: make(chan struct{}), release: make(chan struct{})}
	s, err := PrepareSession(`{"server":"127.0.0.1:443","tls_insecure":true}`, "", protector, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	done := make(chan error, 1)
	go func() { done <- s.Connect() }()
	select {
	case <-protector.entered:
	case <-time.After(time.Second):
		close(protector.release)
		t.Fatal("connect did not reach socket protection")
	}
	s.Cancel()
	close(protector.release)
	select {
	case err := <-done:
		if !errors.Is(err, context.Canceled) {
			t.Errorf("Connect error = %v, want cancellation", err)
		}
	case <-time.After(time.Second):
		t.Fatal("connect did not return after cancellation")
	}
	if s.currentClient() != nil {
		t.Fatal("cancelled connection published a client")
	}
}

func TestRealmStartupLogsAndValidationOmitCredentials(t *testing.T) {
	logs := captureLogs(t)
	const secret = "review-only-secret"
	s, err := NewSession(`{"server":"realm://`+secret+`@realm.example/private-room?stun=private","lazy":true}`, "", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	_ = s.Close()
	if got := logs.linesMentioning(secret); len(got) > 0 {
		t.Fatal("Realm credential reached the native log handler")
	}
	if got := logs.linesMentioning("realm://realm.example"); len(got) != 1 {
		t.Error("startup log should identify the rendezvous host")
	}
	err = ValidateConfig(`{"server":"realm://` + secret + `%zz@realm.example/" }`)
	if err == nil || strings.Contains(err.Error(), secret) {
		t.Fatal("malformed Realm addresses should return a safe error")
	}
}

type delayedTunClose struct {
	directTestTun
	entered chan struct{}
	release chan struct{}
}

func (tun *delayedTunClose) Close() error {
	close(tun.entered)
	<-tun.release
	return nil
}

func TestClosingSessionCannotAttachAnotherTUN(t *testing.T) {
	s, err := NewSession(`{"server":"127.0.0.1:443","lazy":true}`, "", nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	old := &delayedTunClose{entered: make(chan struct{}), release: make(chan struct{})}
	s.tun = &activeTUN{iface: old}
	done := make(chan error, 1)
	go func() { done <- s.Close() }()
	select {
	case <-old.entered:
	case <-time.After(time.Second):
		close(old.release)
		t.Fatal("close did not reach the old TUN")
	}
	err = s.StartTUN(-1, 1500, "", "", "enabled", "", "")
	close(old.release)
	if err == nil || !strings.Contains(err.Error(), "session is closing") {
		t.Errorf("StartTUN returned %v while Close was running", err)
	}
	if err := <-done; err != nil || s.tun != nil {
		t.Fatalf("close returned %v, TUN retained = %t", err, s.tun != nil)
	}
}
