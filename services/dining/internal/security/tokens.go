package security

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"fmt"
	"io"
)

// NewUUID generates a random RFC 4122 version 4 UUID.
func NewUUID() string {
	var b [16]byte
	if _, err := io.ReadFull(rand.Reader, b[:]); err != nil {
		panic("crypto/rand failed: " + err.Error())
	}
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	return fmt.Sprintf("%08x-%04x-%04x-%04x-%012x",
		b[0:4], b[4:6], b[6:8], b[8:10], b[10:16])
}

// RandomHex returns n random bytes encoded as lowercase hex.
func RandomHex(n int) string {
	b := make([]byte, n)
	if _, err := io.ReadFull(rand.Reader, b); err != nil {
		panic("crypto/rand failed: " + err.Error())
	}
	return hex.EncodeToString(b)
}

// GenerateSessionToken returns a 256-bit random opaque Bearer token encoded as unpadded Base64URL.
func GenerateSessionToken() string {
	b := make([]byte, 32)
	if _, err := io.ReadFull(rand.Reader, b); err != nil {
		panic("crypto/rand failed: " + err.Error())
	}
	return base64.RawURLEncoding.EncodeToString(b)
}

// HashSessionToken returns the lowercase SHA-256 hex digest of a session token.
func HashSessionToken(token string) string {
	sum := sha256.Sum256([]byte(token))
	return hex.EncodeToString(sum[:])
}

// VerifySessionToken compares a plaintext token against its stored SHA-256 hex digest in constant time.
func VerifySessionToken(token, storedHash string) bool {
	if token == "" || len(storedHash) != sha256.Size*2 {
		return false
	}
	actual := HashSessionToken(token)
	return subtle.ConstantTimeCompare([]byte(actual), []byte(storedHash)) == 1
}

// IsValidUUID checks canonical 36-char UUID syntax strictly.
func IsValidUUID(raw string) bool {
	if len(raw) != 36 {
		return false
	}
	for i := 0; i < 36; i++ {
		c := raw[i]
		if i == 8 || i == 13 || i == 18 || i == 23 {
			if c != '-' {
				return false
			}
			continue
		}
		isHex := (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')
		if !isHex {
			return false
		}
	}
	return true
}
