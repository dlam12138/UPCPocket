package security

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/binary"
	"encoding/hex"
	"fmt"
)

// EmailHasher computes keyed HMAC-SHA-256 digests so plaintext school emails are never persisted.
type EmailHasher struct {
	key []byte
}

func NewEmailHasher(secret string) *EmailHasher {
	return &EmailHasher{key: []byte(secret)}
}

func (h *EmailHasher) HashEmail(normalizedEmail string) string {
	m := hmac.New(sha256.New, h.key)
	m.Write([]byte("email:" + normalizedEmail))
	return hex.EncodeToString(m.Sum(nil))
}

// OTPHasher computes keyed HMAC-SHA-256 digests bound to email hash and purpose.
type OTPHasher struct {
	key []byte
}

func NewOTPHasher(secret string) *OTPHasher {
	return &OTPHasher{key: []byte(secret)}
}

func (h *OTPHasher) HashOTP(emailHash, purpose, code string) string {
	m := hmac.New(sha256.New, h.key)
	m.Write([]byte("otp:" + emailHash + ":" + purpose + ":" + code))
	return hex.EncodeToString(m.Sum(nil))
}

func (h *OTPHasher) VerifyOTP(emailHash, purpose, code, storedHash string) bool {
	if len(storedHash) != sha256.Size*2 {
		return false
	}
	actual := h.HashOTP(emailHash, purpose, code)
	return subtle.ConstantTimeCompare([]byte(actual), []byte(storedHash)) == 1
}

// GenerateOTP6 generates a uniformly distributed 6-digit numeric code using crypto/rand rejection sampling.
func GenerateOTP6() string {
	const limit uint32 = 1_000_000
	// Largest multiple of 1_000_000 that fits in uint32.
	const maxUnbiased uint32 = (0xFFFFFFFF / limit) * limit
	var buf [4]byte
	for {
		if _, err := rand.Read(buf[:]); err != nil {
			panic("crypto/rand failed: " + err.Error())
		}
		v := binary.BigEndian.Uint32(buf[:])
		if v < maxUnbiased {
			return fmt.Sprintf("%06d", v%limit)
		}
	}
}
