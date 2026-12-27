package golib

import (
	"fmt"
	"net/netip"
	"sync"
	"time"

	"golang.org/x/net/dns/dnsmessage"
)

const (
	minimumDomainRouteLease = 30 * time.Second
	maximumDomainRouteLease = 5 * time.Minute
)

type domainAddressRegistry struct {
	mu     sync.Mutex
	limit  int
	count  int
	direct map[netip.Addr]map[string]time.Time
	remote map[netip.Addr]time.Time
	// A full registry must not allow an untracked shared address to bypass the
	// tunnel. Suppress direct domain routes until all such answers expire.
	overflowUntil time.Time
}

func newDomainAddressRegistry(limit int) *domainAddressRegistry {
	return &domainAddressRegistry{
		limit: limit, direct: make(map[netip.Addr]map[string]time.Time),
		remote: make(map[netip.Addr]time.Time),
	}
}

func (r *domainAddressRegistry) admit(ruleID string, addresses []netip.Addr, ttl time.Duration, now time.Time) bool {
	if ruleID == "" || len(addresses) == 0 {
		return len(addresses) == 0
	}
	expires := now.Add(min(max(ttl, minimumDomainRouteLease), maximumDomainRouteLease))
	r.mu.Lock()
	defer r.mu.Unlock()
	unique := make(map[netip.Addr]struct{}, len(addresses))
	for _, address := range addresses {
		address = address.Unmap()
		if !address.IsValid() || address.IsUnspecified() || address.IsMulticast() || address.IsLoopback() || address.IsLinkLocalUnicast() {
			return false
		}
		unique[address] = struct{}{}
		r.pruneAddress(address, now)
	}
	additional := 0
	for address := range unique {
		if _, exists := r.direct[address][ruleID]; !exists {
			additional++
		}
	}
	if r.count+additional > r.limit {
		for address := range r.direct {
			r.pruneAddress(address, now)
		}
	}
	if r.count+additional > r.limit {
		return false
	}
	for address := range unique {
		if r.direct[address] == nil {
			r.direct[address] = make(map[string]time.Time)
		}
		r.direct[address][ruleID] = expires
	}
	r.count += additional
	return true
}

func (r *domainAddressRegistry) hasAnyOwner(address netip.Addr, now time.Time) bool {
	if r == nil {
		return false
	}
	address = address.Unmap()
	r.mu.Lock()
	defer r.mu.Unlock()
	if now.Before(r.overflowUntil) || now.Before(r.remote[address]) {
		return false
	}
	delete(r.remote, address)
	r.pruneAddress(address, now)
	return len(r.direct[address]) != 0
}

func (r *domainAddressRegistry) hasRule(ruleID string, address netip.Addr, now time.Time) bool {
	address = address.Unmap()
	r.mu.Lock()
	defer r.mu.Unlock()
	return now.Before(r.direct[address][ruleID])
}

func (r *domainAddressRegistry) pruneAddress(address netip.Addr, now time.Time) {
	rules := r.direct[address]
	for rule, expiry := range rules {
		if !now.Before(expiry) {
			delete(rules, rule)
			r.count--
		}
	}
	if len(rules) == 0 {
		delete(r.direct, address)
	}
}

// A recent remote DNS answer wins when a direct name shares its address.
func (r *domainAddressRegistry) observeRemote(addresses []netip.Addr, ttl time.Duration, now time.Time) {
	if len(addresses) == 0 {
		return
	}
	expiry := now.Add(min(max(ttl, minimumDomainRouteLease), maximumDomainRouteLease))
	r.mu.Lock()
	defer r.mu.Unlock()
	if len(r.remote)+len(addresses) > r.limit {
		for address, until := range r.remote {
			if !now.Before(until) {
				delete(r.remote, address)
			}
		}
	}
	for _, address := range addresses {
		address = address.Unmap()
		if old, exists := r.remote[address]; exists || len(r.remote) < r.limit {
			if expiry.After(old) {
				r.remote[address] = expiry
			}
		} else if expiry.After(r.overflowUntil) {
			r.overflowUntil = expiry
		}
	}
}

// domainAnswerAddresses validates the DNS transaction and only returns A/AAAA
// records reachable from the question through answer-section CNAMEs.
func domainAnswerAddresses(query, response []byte) ([]netip.Addr, time.Duration, error) {
	if err := checkDNSAnswer(query, response); err != nil {
		return nil, 0, err
	}
	var parser dnsmessage.Parser
	header, err := parser.Start(response)
	if err != nil {
		return nil, 0, err
	}
	// A negative or truncated reply carries no usable addresses.
	if header.RCode != dnsmessage.RCodeSuccess || header.Truncated {
		return nil, 0, nil
	}
	question, err := parser.Question()
	if err != nil || question.Class != dnsmessage.ClassINET {
		return nil, 0, fmt.Errorf("invalid DNS answer question")
	}
	qname, err := normalizeDNSName(question.Name.String())
	if err != nil {
		return nil, 0, err
	}
	wantName, ok := dnsQuestionName(query)
	wantType, typeOK := dnsQuestionType(query)
	if !ok || !typeOK || wantName != qname || wantType != uint16(question.Type) {
		return nil, 0, fmt.Errorf("DNS question mismatch")
	}
	if err := parser.SkipAllQuestions(); err != nil {
		return nil, 0, fmt.Errorf("invalid DNS question section: %w", err)
	}
	type cnameRecord struct {
		target string
		ttl    time.Duration
	}
	type addressRecord struct {
		ip  netip.Addr
		ttl time.Duration
	}
	cnames := map[string]cnameRecord{}
	addresses := map[string][]addressRecord{}
	for {
		header, err := parser.AnswerHeader()
		if err == dnsmessage.ErrSectionDone {
			break
		}
		if err != nil {
			return nil, 0, fmt.Errorf("malformed DNS answer header: %w", err)
		}
		if header.Class != dnsmessage.ClassINET {
			if err := parser.SkipAnswer(); err != nil {
				return nil, 0, err
			}
			continue
		}
		owner, err := normalizeDNSName(header.Name.String())
		if err != nil {
			if err := parser.SkipAnswer(); err != nil {
				return nil, 0, err
			}
			continue
		}
		ttl := time.Duration(header.TTL) * time.Second
		switch header.Type {
		case dnsmessage.TypeA:
			body, err := parser.AResource()
			if err != nil {
				return nil, 0, err
			}
			addresses[owner] = append(addresses[owner], addressRecord{ip: netip.AddrFrom4(body.A), ttl: ttl})
		case dnsmessage.TypeAAAA:
			body, err := parser.AAAAResource()
			if err != nil {
				return nil, 0, err
			}
			addresses[owner] = append(addresses[owner], addressRecord{ip: netip.AddrFrom16(body.AAAA), ttl: ttl})
		case dnsmessage.TypeCNAME:
			body, err := parser.CNAMEResource()
			if err != nil {
				return nil, 0, err
			}
			target, err := normalizeDNSName(body.CNAME.String())
			if err == nil {
				cnames[owner] = cnameRecord{target: target, ttl: ttl}
			}
		default:
			if err := parser.SkipAnswer(); err != nil {
				return nil, 0, err
			}
		}
	}
	qtype, _ := dnsQuestionType(query)
	name := qname
	chainTTL := time.Duration(0)
	hasChainTTL := false
	seen := map[string]bool{}
	var out []netip.Addr
	minTTL := time.Duration(0)
	hasMinTTL := false
	for depth := 0; depth < 16; depth++ {
		if seen[name] {
			break
		}
		seen[name] = true
		for _, rec := range addresses[name] {
			if (qtype == 1 && rec.ip.Is4()) || (qtype == dnsTypeAAAA && rec.ip.Is6()) {
				out = append(out, rec.ip)
				ttl := rec.ttl
				if hasChainTTL && chainTTL < ttl {
					ttl = chainTTL
				}
				if !hasMinTTL || ttl < minTTL {
					minTTL = ttl
					hasMinTTL = true
				}
			}
		}
		cname, ok := cnames[name]
		if !ok {
			break
		}
		if !hasChainTTL || cname.ttl < chainTTL {
			chainTTL = cname.ttl
		}
		hasChainTTL = true
		name = cname.target
	}
	return out, minTTL, nil
}

func (r *domainAddressRegistry) hasFresh(ruleID string, addresses []netip.Addr, now time.Time) bool {
	for _, address := range addresses {
		if !r.hasRule(ruleID, address, now) {
			return false
		}
	}
	return true
}
