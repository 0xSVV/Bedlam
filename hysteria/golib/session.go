package golib

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/apernet/hysteria/core/v2/client"
	"github.com/apernet/hysteria/extras/v2/realm"
)

type Session struct {
	closed         atomic.Bool
	tcpFlowFilter  atomic.Pointer[tcpFlowFilterHolder]
	lifetime       context.Context
	cancelLifetime context.CancelFunc
	fastOpen       bool
	connectOnce    sync.Once
	connectClient  func() (*reconnectClient, error)
	connectErr     error

	clientMu sync.Mutex
	client   *reconnectClient

	tunMu sync.Mutex
	tun   *activeTUN

	protector   FdProtector
	directDNSMu sync.RWMutex
	directDNS   *directDNSConfig

	activeConnsMu sync.Mutex
	activeConns   map[net.PacketConn]struct{}

	dnsCache       *dnsCache
	dnsSchedulerMu sync.Mutex
	dnsScheduler   *dnsScheduler

	txBytes atomic.Int64
	rxBytes atomic.Int64
}

func NewSession(configJSON string, directDNSJSON string, protector FdProtector, handler EventHandler) (*Session, error) {
	s, err := PrepareSession(configJSON, directDNSJSON, protector, handler)
	if err != nil {
		return nil, err
	}
	if err := s.Connect(); err != nil {
		_ = s.Close()
		return nil, err
	}
	return s, nil
}

// PrepareSession validates the configuration and allocates an open handle
// without doing network I/O. Cancel or Close can interrupt Connect.
func PrepareSession(configJSON string, directDNSJSON string, protector FdProtector, handler EventHandler) (*Session, error) {
	var cfg clientConfig
	if err := json.Unmarshal([]byte(configJSON), &cfg); err != nil {
		return nil, fmt.Errorf("invalid config JSON: %w", err)
	}
	if err := validateConfig(&cfg); err != nil {
		return nil, err
	}

	log(LogLevelInfo, srcTunnel, "Starting client for %s (auth=%s)",
		serverLabel(cfg.Server), authSummary(cfg.Auth))
	if cfg.Lazy {
		log(LogLevelInfo, srcTunnel, "Lazy mode: connecting when the first connection needs the tunnel")
	}

	directCfg, err := parseDirectDNSConfig(directDNSJSON)
	if err != nil {
		return nil, fmt.Errorf("direct DNS config: %w", err)
	}
	if _, err := newDNSPolicy(directCfg.Domains, "enabled"); err != nil {
		return nil, err
	}
	lifetime, cancelLifetime := context.WithCancel(context.Background())
	s := &Session{
		lifetime:       lifetime,
		cancelLifetime: cancelLifetime,
		fastOpen:       cfg.FastOpen,
		protector:      protector,
		directDNS:      directCfg,
		activeConns:    map[net.PacketConn]struct{}{},
		dnsCache:       newDNSCache(),
	}
	context.AfterFunc(lifetime, s.closeAllActiveConns)

	wrappedHandler := &loggingHandler{inner: handler}
	var configFunc func() (*client.Config, error)
	if isRealmAddr(cfg.Server) {
		configFunc = func() (*client.Config, error) {
			return dialRealm(&cfg, s)
		}
	} else {
		var lastResolved net.Addr
		configFunc = func() (*client.Config, error) {
			addr, rerr := s.resolveHost(cfg.Server)
			if rerr != nil {
				if lastResolved == nil {
					return nil, fmt.Errorf("resolve server: %w", rerr)
				}
				log(LogLevelWarn, srcDNS, "Re-resolve failed, using last known address %s: %s",
					lastResolved.String(), rerr)
				addr = lastResolved
			} else {
				lastResolved = addr
			}
			return buildCoreConfig(&cfg, addr, s)
		}
	}
	s.connectClient = func() (*reconnectClient, error) {
		return newReconnectClient(
			func() (*client.Config, error) {
				if err := lifetime.Err(); err != nil {
					return nil, err
				}
				return configFunc()
			},
			wrappedHandler,
			func() (int64, int64) {
				return s.txBytes.Load(), s.rxBytes.Load()
			},
			cfg.TLSECH != "",
			cfg.Lazy,
		)
	}
	return s, nil
}

// Connect starts the session once. An initial transient failure can leave
// the reconnect client running. Lazy mode waits for the first tunneled flow.
func (s *Session) Connect() error {
	s.connectOnce.Do(func() {
		if err := s.lifetimeContext().Err(); err != nil {
			s.connectErr = err
			return
		}
		connect := s.connectClient
		s.connectClient = nil
		if connect == nil {
			s.connectErr = errors.New("session was not prepared")
			return
		}
		rc, err := connect()
		if err != nil {
			s.connectErr = err
			log(LogLevelError, srcTunnel, "Connection failed: %s", err.Error())
			return
		}
		s.clientMu.Lock()
		if err := s.lifetimeContext().Err(); err != nil {
			s.clientMu.Unlock()
			_ = rc.Close()
			s.connectErr = err
			return
		}
		s.client = rc
		s.clientMu.Unlock()
	})
	return s.connectErr
}

// Cancel signals outstanding I/O without waiting for the dial or TUN to unwind.
func (s *Session) Cancel() {
	if s.cancelLifetime != nil {
		s.cancelLifetime()
	}
}

func ValidateConfig(configJSON string) error {
	var cfg clientConfig
	if err := json.Unmarshal([]byte(configJSON), &cfg); err != nil {
		return fmt.Errorf("invalid config JSON: %w", err)
	}
	return validateConfig(&cfg)
}

func validateConfig(cfg *clientConfig) error {
	if cfg.Server == "" {
		return fmt.Errorf("server address required")
	}
	if isRealmAddr(cfg.Server) {
		if _, err := realm.ParseAddr(cfg.Server); err != nil {
			return invalidRealmAddress(err)
		}
	} else if err := validateServerAddress(cfg); err != nil {
		return err
	}
	if err := validateHopInterval(cfg); err != nil {
		return err
	}
	if cfg.TLSCA != "" {
		if !x509AppendOK(cfg.TLSCA) {
			return fmt.Errorf("invalid CA PEM")
		}
	}
	if (cfg.TLSClientCert != "") != (cfg.TLSClientKey != "") {
		return fmt.Errorf("client cert and key must be set together")
	}
	if cfg.TLSClientCert != "" {
		if err := validateClientKeyPair(cfg.TLSClientCert, cfg.TLSClientKey); err != nil {
			return err
		}
	}
	if cfg.TLSECH != "" {
		if _, err := parseECHConfigList(cfg.TLSECH); err != nil {
			return fmt.Errorf("invalid ECH config list: %w", err)
		}
	}
	if err := validateObfs(cfg); err != nil {
		return err
	}
	if cfg.TLSPinSHA256 != "" && !validCertificatePin(cfg.TLSPinSHA256) {
		return fmt.Errorf("TLS pin must be a SHA-256 certificate hash in hexadecimal")
	}
	if err := validateQUICBounds(cfg); err != nil {
		return err
	}
	return nil
}

func validateObfs(cfg *clientConfig) error {
	obfsType := strings.ToLower(cfg.ObfsType)
	switch obfsType {
	case "", "plain":
		return nil
	case "salamander":
		if len(cfg.ObfsPassword) < 4 {
			return fmt.Errorf("Salamander password must be at least 4 bytes")
		}
		return nil
	case "gecko":
		if len(cfg.ObfsPassword) < 4 {
			return fmt.Errorf("Gecko password must be at least 4 bytes")
		}
		return validateGeckoSizes(cfg.ObfsGeckoMinPacketSize, cfg.ObfsGeckoMaxPacketSize)
	default:
		return fmt.Errorf("unsupported obfs type %q", cfg.ObfsType)
	}
}

// Mirrors the bounds enforced by obfs.WrapPacketConnGecko: zero means the
// upstream default (512/1200), the hard ceiling is its 2048-byte buffer.
func validateGeckoSizes(minPkt, maxPkt int) error {
	const (
		defaultMin = 512
		defaultMax = 1200
		ceiling    = 2048
	)
	if minPkt == 0 {
		minPkt = defaultMin
	}
	if maxPkt == 0 {
		maxPkt = defaultMax
	}
	if minPkt <= 0 || minPkt > maxPkt || maxPkt > ceiling {
		return fmt.Errorf("gecko packet size must satisfy 0 < min (%d) <= max (%d) <= %d",
			minPkt, maxPkt, ceiling)
	}
	return nil
}

func validateQUICBounds(cfg *clientConfig) error {
	const minWindow = 16384
	windows := []struct {
		name  string
		value uint64
	}{
		{"init_stream_receive_window", cfg.InitStreamReceiveWindow},
		{"max_stream_receive_window", cfg.MaxStreamReceiveWindow},
		{"init_conn_receive_window", cfg.InitConnReceiveWindow},
		{"max_conn_receive_window", cfg.MaxConnReceiveWindow},
	}
	for _, w := range windows {
		if w.value != 0 && w.value < minWindow {
			return fmt.Errorf("%s (%d) must be at least %d", w.name, w.value, minWindow)
		}
	}
	if cfg.MaxIdleTimeoutSec != 0 && (cfg.MaxIdleTimeoutSec < 4 || cfg.MaxIdleTimeoutSec > 120) {
		return fmt.Errorf("max_idle_timeout (%ds) must be between 4 and 120 seconds", cfg.MaxIdleTimeoutSec)
	}
	if cfg.KeepAlivePeriodSec != 0 && (cfg.KeepAlivePeriodSec < 2 || cfg.KeepAlivePeriodSec > 60) {
		return fmt.Errorf("keep_alive_period (%ds) must be between 2 and 60 seconds", cfg.KeepAlivePeriodSec)
	}
	return nil
}

func (s *Session) Close() error {
	if !s.closed.CompareAndSwap(false, true) {
		return nil
	}

	s.Cancel()
	log(LogLevelInfo, srcTunnel, "Closing session...")

	s.clientMu.Lock()
	c := s.client
	s.client = nil
	s.clientMu.Unlock()

	s.dnsCache.clear()
	s.dnsSchedulerMu.Lock()
	scheduler := s.dnsScheduler
	s.dnsSchedulerMu.Unlock()
	// Each task starts promptly so a stuck dial or DNS worker cannot delay
	// the release of the other resources. Apply one deadline to the teardown.
	done := make(chan error, 3)
	go func() { done <- s.StopTUN() }()
	go func() {
		scheduler.close()
		done <- nil
	}()
	go func() {
		s.closeAllActiveConns()
		if c == nil {
			done <- nil
			return
		}
		done <- c.Close()
	}()
	var errs []error
	deadline := time.NewTimer(3 * time.Second)
	defer deadline.Stop()
	for range cap(done) {
		select {
		case err := <-done:
			if err != nil {
				errs = append(errs, err)
			}
		case <-deadline.C:
			log(LogLevelWarn, srcTunnel, "Session cleanup timed out")
			return errors.Join(append(errs, errors.New("session cleanup timed out"))...)
		}
	}

	log(LogLevelInfo, srcTunnel, "Session closed (tx=%dB rx=%dB)",
		s.txBytes.Load(), s.rxBytes.Load())
	return errors.Join(errs...)
}

func (s *Session) CheckConnection() {
	if c := s.currentClient(); c != nil {
		c.poke()
	}
}

func (s *Session) ResetConnections() {
	log(LogLevelInfo, srcTunnel, "Resetting upstream connections")
	s.dnsCache.clear()
	s.tunMu.Lock()
	if s.tun != nil && s.tun.directCache != nil {
		s.tun.directCache.clear()
	}
	s.tunMu.Unlock()
	s.resetUpstream()
}

func (s *Session) ResetConnectionsKeepingDNSCache() {
	log(LogLevelInfo, srcTunnel, "Resetting upstream connections, keeping the DNS cache")
	s.resetUpstream()
}

// SetDNSCacheEnabled changes only response reuse. It does not replace the TUN,
// upstream transports, or active connections.
func (s *Session) SetDNSCacheEnabled(enabled bool) {
	s.tunMu.Lock()
	defer s.tunMu.Unlock()
	s.dnsCache.setEnabled(enabled)
	if s.tun != nil && s.tun.directCache != nil {
		s.tun.directCache.setEnabled(enabled)
	}
}

func (s *Session) resetUpstream() {
	s.closeAllActiveConns()
	if c := s.currentClient(); c != nil {
		c.requestReset()
	}
}

func (s *Session) GetTxBytes() int64 { return s.txBytes.Load() }

func (s *Session) GetRxBytes() int64 { return s.rxBytes.Load() }

func (s *Session) addTx(n int) {
	if n > 0 {
		s.txBytes.Add(int64(n))
	}
}

func (s *Session) addRx(n int) {
	if n > 0 {
		s.rxBytes.Add(int64(n))
	}
}

func (s *Session) currentClient() *reconnectClient {
	s.clientMu.Lock()
	defer s.clientMu.Unlock()
	return s.client
}

func (s *Session) dnsWorkScheduler() *dnsScheduler {
	s.dnsSchedulerMu.Lock()
	defer s.dnsSchedulerMu.Unlock()
	if s.closed.Load() {
		return nil
	}
	if s.dnsScheduler == nil {
		s.dnsScheduler = newDNSScheduler(dnsMaxExecuting, dnsMaxQueued)
	}
	return s.dnsScheduler
}

func (s *Session) protectPacketConn(conn net.PacketConn) error {
	p := s.protector
	if p == nil {
		return nil
	}
	udpConn, ok := conn.(*net.UDPConn)
	if !ok {
		return nil
	}
	rawConn, err := udpConn.SyscallConn()
	if err != nil {
		return fmt.Errorf("access raw socket for protect(): %w", err)
	}
	var protected bool
	var seenFd int32
	_ = rawConn.Control(func(fd uintptr) {
		seenFd = int32(fd)
		protected = p.Protect(seenFd)
	})
	if !protected {
		return fmt.Errorf("VpnService.protect(fd=%d) returned false", seenFd)
	}
	return nil
}

func (s *Session) bindAndProtectPacketConn(conn net.PacketConn) error {
	udpConn, ok := conn.(*net.UDPConn)
	if !ok {
		return fmt.Errorf("Direct socket must be a UDP socket")
	}
	rawConn, err := udpConn.SyscallConn()
	if err != nil {
		return fmt.Errorf("access raw socket for binding/protection: %w", err)
	}
	var boundAndProtected bool
	var seenFD int32
	if err := rawConn.Control(func(fd uintptr) {
		seenFD = int32(fd)
		if s.protector != nil {
			boundAndProtected = s.protector.BindAndProtect(seenFD)
		}
	}); err != nil {
		return err
	}
	if !boundAndProtected {
		return fmt.Errorf("bind/protect UDP socket fd=%d failed", seenFD)
	}
	return nil
}

func (s *Session) registerActiveConn(c net.PacketConn) {
	s.activeConnsMu.Lock()
	if s.closed.Load() || s.lifetimeContext().Err() != nil {
		s.activeConnsMu.Unlock()
		_ = c.Close()
		return
	}
	s.activeConns[c] = struct{}{}
	s.activeConnsMu.Unlock()
}

func (s *Session) unregisterActiveConn(c net.PacketConn) {
	s.activeConnsMu.Lock()
	delete(s.activeConns, c)
	s.activeConnsMu.Unlock()
}

func (s *Session) closeAllActiveConns() {
	s.activeConnsMu.Lock()
	conns := make([]net.PacketConn, 0, len(s.activeConns))
	for c := range s.activeConns {
		conns = append(conns, c)
	}
	s.activeConns = map[net.PacketConn]struct{}{}
	s.activeConnsMu.Unlock()
	for _, c := range conns {
		_ = c.Close()
	}
}
