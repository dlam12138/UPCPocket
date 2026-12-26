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

type IPHasher struct {
	key []byte
}

func NewIPHasher(secret string) *IPHasher {
	return &IPHasher{key: []byte(secret)}
}

func (h *IPHasher) HashString(value string) string {
	mac := hmac.New(sha256.New, h.key)
	mac.Write([]byte(strings.ToLower(strings.TrimSpace(value))))
	return hex.EncodeToString(mac.Sum(nil))
}

func (h *IPHasher) HashIP(addr netip.Addr) string {
	if !addr.IsValid() {
		return h.HashString("unknown")
	}
	return h.HashString("ip:" + addr.Unmap().String())
}

func ExtractClientIP(r *http.Request, trustedProxies []netip.Prefix) netip.Addr {
	remoteAddr := parseRemoteIP(r.RemoteAddr)
	if !remoteAddr.IsValid() || !isTrusted(remoteAddr, trustedProxies) {
		return remoteAddr
	}
	if xff := strings.TrimSpace(r.Header.Get("X-Forwarded-For")); xff != "" {
		parts := strings.Split(xff, ",")
		for i := len(parts) - 1; i >= 0; i-- {
			candidate, err := netip.ParseAddr(strings.TrimSpace(parts[i]))
			if err != nil {
				continue
			}
			candidate = candidate.Unmap()
			if !isTrusted(candidate, trustedProxies) {
				return candidate
			}
		}
	}
	if xri := strings.TrimSpace(r.Header.Get("X-Real-IP")); xri != "" {
		if candidate, err := netip.ParseAddr(xri); err == nil {
			return candidate.Unmap()
		}
	}
	return remoteAddr
}

func parseRemoteIP(raw string) netip.Addr {
	host, _, err := net.SplitHostPort(strings.TrimSpace(raw))
	if err != nil {
		host = strings.TrimSpace(raw)
	}
	addr, err := netip.ParseAddr(host)
	if err != nil {
		return netip.Addr{}
	}
	return addr.Unmap()
}

func isTrusted(addr netip.Addr, prefixes []netip.Prefix) bool {
	for _, p := range prefixes {
		if p.Contains(addr) {
			return true
		}
	}
	return false
}
