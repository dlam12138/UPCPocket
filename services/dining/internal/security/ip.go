package security

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"net"
	"net/http"
	"net/netip"
	"strings"
)

// IPHasher computes keyed HMAC-SHA-256 digests so raw student IPs are never stored.
type IPHasher struct {
	key []byte
}

func NewIPHasher(secret string) *IPHasher {
	return &IPHasher{key: []byte(secret)}
}

// ExtractClientIP resolves the caller IP while preventing spoofed X-Forwarded-For headers.
func ExtractClientIP(r *http.Request, trustedProxies []netip.Prefix) netip.Addr {
	remote := parseAddr(r.RemoteAddr)
	if !remote.IsValid() {
		return netip.Addr{}
	}
	if !isTrusted(remote, trustedProxies) {
		return remote
	}
	xff := r.Header.Values("X-Forwarded-For")
	if len(xff) > 0 {
		var hops []string
		for _, line := range xff {
			for _, part := range strings.Split(line, ",") {
				if trimmed := strings.TrimSpace(part); trimmed != "" {
					hops = append(hops, trimmed)
				}
			}
		}
		for i := len(hops) - 1; i >= 0; i-- {
			addr := parseAddr(hops[i])
			if !addr.IsValid() {
				continue
			}
			if !isTrusted(addr, trustedProxies) {
				return addr
			}
		}
	}
	if realIP := parseAddr(strings.TrimSpace(r.Header.Get("X-Real-IP"))); realIP.IsValid() {
		return realIP
	}
	return remote
}

func parseAddr(raw string) netip.Addr {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return netip.Addr{}
	}
	if host, _, err := net.SplitHostPort(trimmed); err == nil {
		trimmed = host
	}
	addr, err := netip.ParseAddr(trimmed)
	if err != nil {
		return netip.Addr{}
	}
	return addr.Unmap()
}

func isTrusted(addr netip.Addr, trusted []netip.Prefix) bool {
	for _, p := range trusted {
		if p.Contains(addr) {
			return true
		}
	}
	return false
}

func (h *IPHasher) HashIP(addr netip.Addr) string {
	canonical := "unknown"
	if addr.IsValid() {
		canonical = addr.Unmap().String()
	}
	return h.mac("ip:" + canonical)
}

func (h *IPHasher) HashSubnet(addr netip.Addr) string {
	if !addr.IsValid() {
		return h.mac("subnet:unknown")
	}
	u := addr.Unmap()
	var prefix netip.Prefix
	if u.Is4() {
		prefix = netip.PrefixFrom(u, 24).Masked()
	} else {
		prefix = netip.PrefixFrom(u, 64).Masked()
	}
	return h.mac("subnet:" + prefix.String())
}

func (h *IPHasher) mac(msg string) string {
	m := hmac.New(sha256.New, h.key)
	m.Write([]byte(msg))
	return hex.EncodeToString(m.Sum(nil))
}
