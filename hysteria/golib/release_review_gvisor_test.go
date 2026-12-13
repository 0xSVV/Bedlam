//go:build with_gvisor

package golib

import (
	"sync"
	"testing"

	"golang.org/x/sys/unix"
)

func TestConcurrentCloseAndGVisorStartTUNRetainsNoInterface(t *testing.T) {
	for range 8 {
		s, err := NewSession(`{"server":"127.0.0.1:443","lazy":true}`, "", nil, nil)
		if err != nil {
			t.Fatal(err)
		}
		pair, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_DGRAM, 0)
		if err != nil {
			_ = s.Close()
			t.Fatal(err)
		}
		var wg sync.WaitGroup
		wg.Add(2)
		go func() {
			defer wg.Done()
			_ = s.StartTUN(int32(pair[0]), 1500, "172.19.0.1/30", "fdfe:dcba:9876::1/126", "enabled", "", "")
		}()
		go func() {
			defer wg.Done()
			_ = s.Close()
		}()
		wg.Wait()
		_ = unix.Close(pair[0])
		_ = unix.Close(pair[1])

		s.tunMu.Lock()
		retained := s.tun != nil
		s.tunMu.Unlock()
		if retained {
			t.Fatal("closed session retained a live gVisor TUN interface")
		}
	}
}
