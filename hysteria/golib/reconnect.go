package golib

import (
	"context"
	"crypto/tls"
	"crypto/x509"
	"errors"
	"fmt"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	utls "github.com/refraction-networking/utls"

	"github.com/apernet/hysteria/core/v2/client"
	coreErrs "github.com/apernet/hysteria/core/v2/errors"
	"github.com/apernet/hysteria/extras/v2/realm"
	"github.com/apernet/quic-go"
)

const (
	watchdogInterval = 30 * time.Second
	idleProbeTicks   = 2
	probeDNSServer   = "1.1.1.1:53"

	dialBackoffBase = 1 * time.Second
	dialBackoffMax  = 30 * time.Second
)

type probeDecision int

const (
	probeNone probeDecision = iota
	probeStalled
	probeIdle
)

var (
	errConnectionsReset = errors.New("connections reset")
	errDialBackoff      = errors.New("dial backoff")
	errAwaitingFirstUse = errors.New("lazy: waiting for the first connection")
)

type reconnectClient struct {
	configFunc    func() (*client.Config, error)
	handler       EventHandler
	statsFunc     func() (tx, rx int64)
	echConfigured bool

	mu          sync.Mutex
	inner       client.Client
	clientToken uint64 // guarded by mu; never derived from interface comparability
	closed      bool
	fatal       atomic.Bool
	attempt     atomic.Int32
	generation  uint64 // guarded by mu; bumped on every state transition
	sessionSeq  atomic.Uint64

	awaitingFirstUse atomic.Bool

	eventMu        sync.Mutex
	lastEmittedGen uint64 // guarded by eventMu

	dialMu       sync.Mutex
	stopWatchdog chan struct{}
	watchdogDone chan struct{}
	pokeCh       chan struct{}
	resetCh      chan struct{}

	backoffMu  sync.Mutex
	nextDialAt time.Time
	backoffCur time.Duration

	idleTicks int32

	lastTx int64
	lastRx int64
}

func (rc *reconnectClient) dialThrottled() bool {
	rc.backoffMu.Lock()
	defer rc.backoffMu.Unlock()
	return !rc.nextDialAt.IsZero() && time.Now().Before(rc.nextDialAt)
}

func (rc *reconnectClient) noteDialFailure() {
	rc.backoffMu.Lock()
	defer rc.backoffMu.Unlock()
	switch {
	case rc.backoffCur == 0:
		rc.backoffCur = dialBackoffBase
	case rc.backoffCur < dialBackoffMax:
		rc.backoffCur *= 2
		if rc.backoffCur > dialBackoffMax {
			rc.backoffCur = dialBackoffMax
		}
	}
	rc.nextDialAt = time.Now().Add(rc.backoffCur)
}

func (rc *reconnectClient) resetBackoff() {
	rc.backoffMu.Lock()
	rc.backoffCur = 0
	rc.nextDialAt = time.Time{}
	rc.backoffMu.Unlock()
}

func (rc *reconnectClient) nextGen() uint64 {
	rc.mu.Lock()
	rc.generation++
	g := rc.generation
	rc.mu.Unlock()
	return g
}

func (rc *reconnectClient) emit(gen uint64, fn func()) {
	rc.eventMu.Lock()
	defer rc.eventMu.Unlock()
	if gen <= rc.lastEmittedGen {
		return
	}
	rc.lastEmittedGen = gen
	if rc.handler != nil {
		fn()
	}
}

func newReconnectClient(
	cf func() (*client.Config, error),
	h EventHandler,
	statsFunc func() (tx, rx int64),
	echConfigured bool,
	lazy bool,
) (*reconnectClient, error) {
	rc := &reconnectClient{
		configFunc:    cf,
		handler:       h,
		statsFunc:     statsFunc,
		echConfigured: echConfigured,
		stopWatchdog:  make(chan struct{}),
		watchdogDone:  make(chan struct{}),
		pokeCh:        make(chan struct{}, 1),
		resetCh:       make(chan struct{}, 1),
	}
	rc.awaitingFirstUse.Store(lazy)
	if err := rc.dial(false); err != nil && !errors.Is(err, errAwaitingFirstUse) {
		if rc.isTerminal(err) || errors.Is(err, context.Canceled) {
			close(rc.watchdogDone)
			return nil, err
		}
		gen := rc.nextGen()
		attempt := rc.attempt.Add(1)
		rc.emit(gen, func() {
			rc.handler.OnReconnecting(attempt, fmt.Sprintf("[init] %s", err.Error()))
		})
	}
	go rc.watchdog()
	return rc, nil
}

func (rc *reconnectClient) dial(force bool) error {
	rc.dialMu.Lock()
	defer rc.dialMu.Unlock()

	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() {
		rc.mu.Unlock()
		return coreErrs.ClosedError{}
	}
	if rc.inner != nil {
		rc.mu.Unlock()
		return nil
	}
	rc.mu.Unlock()

	if rc.awaitingFirstUse.Load() {
		return errAwaitingFirstUse
	}
	if !force && rc.dialThrottled() {
		return errDialBackoff
	}

	cfg, err := rc.configFunc()
	if err != nil {
		rc.noteDialFailure()
		return err
	}
	cli, info, err := client.NewClient(cfg)
	if err != nil {
		rc.noteDialFailure()
		return err
	}
	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() {
		rc.mu.Unlock()
		_ = cli.Close()
		return coreErrs.ClosedError{}
	}
	rc.inner = cli
	rc.clientToken++
	rc.sessionSeq.Add(1)
	prevAttempt := rc.attempt.Swap(0)
	rc.generation++
	gen := rc.generation
	rc.mu.Unlock()
	rc.resetBackoff()
	rc.emit(gen, func() {
		rc.handler.OnConnected(info.UDPEnabled, prevAttempt)
	})
	return nil
}

func (rc *reconnectClient) markDead(err error, source string) {
	rc.markDeadIfCurrent(0, err, source)
}

// markDeadIfCurrent retires the client that produced an error. A zero token is
// reserved for explicit resets, which intentionally retire whichever client is
// current.
func (rc *reconnectClient) markDeadIfCurrent(token uint64, err error, source string) bool {
	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() || rc.inner == nil || (token != 0 && token != rc.clientToken) {
		rc.mu.Unlock()
		return false
	}
	old := rc.inner
	rc.inner = nil
	rc.clientToken++
	rc.generation++
	gen := rc.generation
	rc.mu.Unlock()
	attempt := rc.attempt.Add(1)
	_ = old.Close()
	rc.emit(gen, func() {
		rc.handler.OnReconnecting(attempt, fmt.Sprintf("[%s] %s", source, err.Error()))
	})
	return true
}

func (rc *reconnectClient) reset() {
	rc.markDead(errConnectionsReset, srcReset)
	rc.resetBackoff()
	if err := rc.dial(true); err != nil {
		if rc.isTerminal(err) {
			rc.failTerminal(err)
			return
		}
		log(LogLevelDebug, srcReset, "Re-dial after reset failed: %s", err)
	}
}

func (rc *reconnectClient) requestReset() {
	select {
	case rc.resetCh <- struct{}{}:
	default:
	}
}

func (rc *reconnectClient) failTerminal(err error) {
	rc.mu.Lock()
	if rc.closed || rc.inner != nil || !rc.fatal.CompareAndSwap(false, true) {
		rc.mu.Unlock()
		return
	}
	rc.generation++
	gen := rc.generation
	rc.mu.Unlock()
	rc.emit(gen, func() {
		rc.handler.OnDisconnected(err.Error())
	})
}

func (rc *reconnectClient) currentClient(callerSource string) (client.Client, error) {
	c, _, err := rc.currentClientRef(callerSource)
	return c, err
}

func (rc *reconnectClient) currentClientRef(callerSource string) (client.Client, uint64, error) {
	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() {
		rc.mu.Unlock()
		return nil, 0, coreErrs.ClosedError{}
	}
	if rc.inner != nil {
		c := rc.inner
		token := rc.clientToken
		rc.mu.Unlock()
		return c, token, nil
	}
	rc.mu.Unlock()
	if err := rc.dial(false); err != nil {
		if errors.Is(err, errDialBackoff) || errors.Is(err, errAwaitingFirstUse) {
			return nil, 0, err
		}
		if rc.isTerminal(err) {
			rc.failTerminal(err)
			return nil, 0, err
		}
		rc.mu.Lock()
		if rc.closed || rc.fatal.Load() || rc.inner != nil {
			rc.mu.Unlock()
			return nil, 0, err
		}
		rc.generation++
		gen := rc.generation
		rc.mu.Unlock()
		attempt := rc.attempt.Add(1)
		rc.emit(gen, func() {
			rc.handler.OnReconnecting(attempt, fmt.Sprintf("[%s] dial: %s", callerSource, err.Error()))
		})
		return nil, 0, err
	}
	rc.mu.Lock()
	c := rc.inner
	token := rc.clientToken
	rc.mu.Unlock()
	if c == nil {
		return nil, 0, coreErrs.ClosedError{}
	}
	return c, token, nil
}

// SessionSeq identifies the current Hysteria session: it increments every
// time a new inner client connects. DNS resolvers use it to retire sticky
// per-session state, such as a UDP relay judged unusable.
func (rc *reconnectClient) SessionSeq() uint64 {
	return rc.sessionSeq.Load()
}

func (rc *reconnectClient) TCP(addr string) (net.Conn, error) {
	rc.awaitingFirstUse.Store(false)
	c, token, err := rc.currentClientRef(srcStream)
	if err != nil {
		return nil, err
	}
	conn, err := c.TCP(addr)
	if isTunnelDead(err) {
		rc.markDeadIfCurrent(token, err, srcStream)
	}
	return conn, err
}

func (rc *reconnectClient) UDP() (client.HyUDPConn, error) {
	rc.awaitingFirstUse.Store(false)
	c, token, err := rc.currentClientRef(srcStream)
	if err != nil {
		return nil, err
	}
	udp, err := c.UDP()
	if isTunnelDead(err) {
		rc.markDeadIfCurrent(token, err, srcStream)
	}
	return udp, err
}

func (rc *reconnectClient) Close() error {
	rc.mu.Lock()
	if rc.closed {
		rc.mu.Unlock()
		return nil
	}
	rc.closed = true
	inner := rc.inner
	rc.inner = nil
	rc.mu.Unlock()

	close(rc.stopWatchdog)
	var err error
	if inner != nil {
		err = inner.Close()
	}
	<-rc.watchdogDone
	return err
}

func (rc *reconnectClient) watchdog() {
	defer close(rc.watchdogDone)
	ticker := time.NewTicker(watchdogInterval)
	defer ticker.Stop()
	for {
		select {
		case <-rc.stopWatchdog:
			return
		case <-rc.pokeCh:
			rc.checkNow()
		case <-rc.resetCh:
			rc.reset()
		case <-ticker.C:
			rc.tick()
		}
	}
}

func (rc *reconnectClient) poke() {
	select {
	case rc.pokeCh <- struct{}{}:
	default:
	}
}

func (rc *reconnectClient) checkNow() {
	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() {
		rc.mu.Unlock()
		return
	}
	c := rc.inner
	token := rc.clientToken
	rc.mu.Unlock()
	if c == nil {
		if _, err := rc.currentClient(srcWatchdog); err != nil {
			log(LogLevelDebug, srcWatchdog, "Poke re-dial failed: %s", err)
		}
		return
	}
	_, err := dnsOverTCP(c, probeDNSServer, buildDNSQuery())
	if !probeIndicatesDead(err) {
		return
	}
	if !rc.markDeadIfCurrent(token, fmt.Errorf("liveness probe failed: %w", err), srcWatchdog) {
		return
	}
	if _, err := rc.currentClient(srcWatchdog); err != nil {
		log(LogLevelDebug, srcWatchdog, "Re-dial after probe failure failed: %s", err)
	}
}

func (rc *reconnectClient) tick() {
	rc.mu.Lock()
	if rc.closed || rc.fatal.Load() {
		rc.mu.Unlock()
		return
	}
	c := rc.inner
	token := rc.clientToken
	rc.mu.Unlock()

	if c == nil {
		if rc.awaitingFirstUse.Load() {
			return
		}
		log(LogLevelDebug, srcWatchdog, "Down and idle; re-dialing")
		if _, err := rc.currentClient(srcWatchdog); err != nil {
			log(LogLevelDebug, srcWatchdog, "Idle re-dial failed: %s", err)
		}
		return
	}

	if rc.statsFunc == nil {
		return
	}
	tx, rx := rc.statsFunc()
	switch rc.nextProbe(tx, rx) {
	case probeStalled:
		rc.probeIfCurrent(c, token, "Traffic stalled")
	case probeIdle:
		rc.probeIfCurrent(c, token, "Idle")
	}
}

func (rc *reconnectClient) nextProbe(tx, rx int64) probeDecision {
	stalled := tx > rc.lastTx && rx == rc.lastRx
	idle := tx == rc.lastTx && rx == rc.lastRx
	rc.lastTx, rc.lastRx = tx, rx
	switch {
	case stalled:
		rc.idleTicks = 0
		return probeStalled
	case !idle:
		rc.idleTicks = 0
		return probeNone
	}
	rc.idleTicks++
	if rc.idleTicks >= idleProbeTicks {
		rc.idleTicks = 0
		return probeIdle
	}
	return probeNone
}

// Outbound traffic with no return traffic for a full watchdog interval
// suggests a black-holed path that QUIC hasn't noticed yet. Silence is the
// other blind spot: these counters carry payload bytes, not keepalives, so a
// session the server has already dropped looks identical to a quiet one. A
// round trip through the tunnel settles both.
func (rc *reconnectClient) probe(c client.Client, reason string) {
	rc.probeIfCurrent(c, 0, reason)
}

func (rc *reconnectClient) probeIfCurrent(c client.Client, token uint64, reason string) {
	log(LogLevelDebug, srcWatchdog, "%s; probing tunnel", reason)
	_, err := dnsOverTCP(c, probeDNSServer, buildDNSQuery())
	if probeIndicatesDead(err) {
		rc.markDeadIfCurrent(token, fmt.Errorf("%s probe failed: %w", strings.ToLower(reason), err), srcWatchdog)
	}
}

func isTunnelDead(err error) bool {
	if err == nil {
		return false
	}
	var closedErr coreErrs.ClosedError
	if errors.As(err, &closedErr) {
		return true
	}
	var connectErr coreErrs.ConnectError
	return errors.As(err, &connectErr)
}

func probeIndicatesDead(err error) bool {
	// The resolver can be slow, filtered, or unreachable on a healthy
	// relay. Only transport failure justifies dropping other active streams.
	var idle *quic.IdleTimeoutError
	var transport *quic.TransportError
	var application *quic.ApplicationError
	var reset *quic.StatelessResetError
	return isTunnelDead(err) || errors.As(err, &idle) || errors.As(err, &transport) ||
		errors.As(err, &application) || errors.As(err, &reset)
}

func (rc *reconnectClient) isTerminal(err error) bool {
	if err == nil {
		return false
	}
	var authErr coreErrs.AuthError
	if errors.As(err, &authErr) {
		return true
	}
	var cfgErr coreErrs.ConfigError
	if errors.As(err, &cfgErr) {
		return true
	}
	var realmStatus *realm.StatusError
	if errors.As(err, &realmStatus) && (realmStatus.StatusCode == 401 || realmStatus.StatusCode == 403) {
		return true
	}
	if errors.Is(err, errCertificatePinMismatch) {
		return true
	}
	var hostnameErr x509.HostnameError
	var authorityErr x509.UnknownAuthorityError
	var invalidCert x509.CertificateInvalidError
	if errors.As(err, &hostnameErr) || errors.As(err, &authorityErr) || errors.As(err, &invalidCert) {
		return true
	}
	var quicErr *quic.TransportError
	if errors.As(err, &quicErr) && !quicErr.Remote && quicErr.ErrorCode == quic.InternalError {
		// In the Chrome/uTLS path quic-go can flatten a local certificate
		// rejection into the transport error message without the TLS cause.
		message := strings.TrimPrefix(quicErr.ErrorMessage, "tls: ")
		if strings.HasPrefix(message, "failed to verify certificate:") ||
			message == errCertificatePinMismatch.Error() {
			return true
		}
	}
	var echErr *tls.ECHRejectionError
	if errors.As(err, &echErr) {
		return true
	}
	var uechErr *utls.ECHRejectionError
	if errors.As(err, &uechErr) {
		return true
	}
	// When ECH is rejected, crypto/tls ignores InsecureSkipVerify and skips
	// VerifyPeerCertificate, so self-signed/pinned setups surface a stale ECH
	// config as a certificate verification failure instead of
	// ECHRejectionError. Retrying cannot succeed in either case.
	if rc.echConfigured {
		var certErr *tls.CertificateVerificationError
		if errors.As(err, &certErr) {
			return true
		}
		var ucertErr *utls.CertificateVerificationError
		if errors.As(err, &ucertErr) {
			return true
		}
	}
	return false
}
