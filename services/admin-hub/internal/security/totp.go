package security

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hkdf"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha1"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base32"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/url"
	"strings"

	"github.com/skip2/go-qrcode"
)

const (
	TOTPDigits          = 6
	TOTPPeriodSec       = 30
	totpSecretLen       = 20
	totpEncPrefix       = "v1:"
	totpQRDataURLPrefix = "data:image/png;base64,"
	totpQRSizePx        = 240
	recoveryAlphabet    = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
)

var (
	b32NoPad = base32.StdEncoding.WithPadding(base32.NoPadding)
	ErrBadTOTPEnc = errors.New("invalid encrypted totp secret")
)

// DeriveTOTPKey derives a 32-byte AES-256 key from a master secret using HKDF-SHA256.
func DeriveTOTPKey(masterSecret string) ([]byte, error) {
	if len(masterSecret) < 16 {
		return nil, errors.New("totp master secret too short")
	}
	return hkdf.Key(sha256.New, []byte(masterSecret), []byte("upcpocket-admin-hub"), "totp-secret-v1", 32)
}

// EncryptTOTPSecret seals a raw TOTP secret with AES-256-GCM and a random 12-byte nonce.
func EncryptTOTPSecret(key, secret []byte) (string, error) {
	if len(key) != 32 || len(secret) == 0 {
		return "", errors.New("invalid key or totp secret")
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return "", err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return "", err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := io.ReadFull(rand.Reader, nonce); err != nil {
		return "", err
	}
	ct := gcm.Seal(nonce, nonce, secret, nil)
	return totpEncPrefix + base64.StdEncoding.EncodeToString(ct), nil
}

// DecryptTOTPSecret opens a value previously produced by EncryptTOTPSecret.
func DecryptTOTPSecret(key []byte, enc string) ([]byte, error) {
	if len(key) != 32 || !strings.HasPrefix(enc, totpEncPrefix) {
		return nil, ErrBadTOTPEnc
	}
	raw, err := base64.StdEncoding.DecodeString(strings.TrimPrefix(enc, totpEncPrefix))
	if err != nil {
		return nil, ErrBadTOTPEnc
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	if len(raw) < gcm.NonceSize()+gcm.Overhead() {
		return nil, ErrBadTOTPEnc
	}
	nonce := raw[:gcm.NonceSize()]
	body := raw[gcm.NonceSize():]
	return gcm.Open(nil, nonce, body, nil)
}

// GenerateTOTPSecret returns 20 random bytes and its unpadded uppercase Base32 representation.
func GenerateTOTPSecret() ([]byte, string, error) {
	raw := make([]byte, totpSecretLen)
	if _, err := io.ReadFull(rand.Reader, raw); err != nil {
		return nil, "", err
	}
	return raw, b32NoPad.EncodeToString(raw), nil
}

// BuildOtpAuthURI formats a standard RFC 6238 otpauth URI.
func BuildOtpAuthURI(issuer, account, secretBase32 string) string {
	label := url.PathEscape(issuer + ":" + account)
	q := url.Values{}
	q.Set("secret", secretBase32)
	q.Set("issuer", issuer)
	q.Set("algorithm", "SHA1")
	q.Set("digits", fmt.Sprintf("%d", TOTPDigits))
	q.Set("period", fmt.Sprintf("%d", TOTPPeriodSec))
	return "otpauth://totp/" + label + "?" + strings.ReplaceAll(q.Encode(), "+", "%20")
}

// GenerateTOTPQRCodeDataURL encodes an otpauth TOTP URI into an inline PNG data URL locally.
func GenerateTOTPQRCodeDataURL(otpauthURI string) (string, error) {
	if !strings.HasPrefix(otpauthURI, "otpauth://totp/") {
		return "", errors.New("invalid otpauth uri")
	}
	pngBytes, err := qrcode.Encode(otpauthURI, qrcode.Medium, totpQRSizePx)
	if err != nil {
		return "", err
	}
	return totpQRDataURLPrefix + base64.StdEncoding.EncodeToString(pngBytes), nil
}

// ComputeTOTP generates the 6-digit RFC 6238 code for a given time step counter.
func ComputeTOTP(secret []byte, step int64) string {
	var msg [8]byte
	binary.BigEndian.PutUint64(msg[:], uint64(step))
	mac := hmac.New(sha1.New, secret)
	mac.Write(msg[:])
	sum := mac.Sum(nil)
	offset := sum[len(sum)-1] & 0x0f
	code := (uint32(sum[offset]&0x7f) << 24) |
		(uint32(sum[offset+1]) << 16) |
		(uint32(sum[offset+2]) << 8) |
		uint32(sum[offset+3])
	return fmt.Sprintf("%06d", code%1_000_000)
}

// VerifyTOTP checks a 6-digit code across [step-1, step+1] and rejects replayed steps <= lastUsedStep.
func VerifyTOTP(secret []byte, code string, nowUnix, lastUsedStep int64) (int64, bool) {
	trimmed := strings.TrimSpace(code)
	if len(trimmed) != TOTPDigits || len(secret) == 0 {
		return 0, false
	}
	for i := 0; i < len(trimmed); i++ {
		if trimmed[i] < '0' || trimmed[i] > '9' {
			return 0, false
		}
	}
	curStep := nowUnix / TOTPPeriodSec
	var matched int64
	ok := false
	for delta := int64(-1); delta <= 1; delta++ {
		step := curStep + delta
		if step <= 0 || step <= lastUsedStep {
			continue
		}
		cand := ComputeTOTP(secret, step)
		if subtle.ConstantTimeCompare([]byte(cand), []byte(trimmed)) == 1 {
			matched = step
			ok = true
		}
	}
	return matched, ok
}

// GenerateRecoveryCodes generates n human-readable XXXX-XXXX codes and their SHA-256 hex hashes.
func GenerateRecoveryCodes(n int) ([]string, []string, error) {
	if n <= 0 {
		n = 8
	}
	plain := make([]string, n)
	hashes := make([]string, n)
	buf := make([]byte, 8)
	for i := 0; i < n; i++ {
		if _, err := io.ReadFull(rand.Reader, buf); err != nil {
			return nil, nil, err
		}
		var sb strings.Builder
		for j := 0; j < 8; j++ {
			if j == 4 {
				sb.WriteByte('-')
			}
			sb.WriteByte(recoveryAlphabet[int(buf[j])%len(recoveryAlphabet)])
		}
		code := sb.String()
		plain[i] = code
		hashes[i] = hashRecoveryCode(code)
	}
	return plain, hashes, nil
}

// ConsumeRecoveryCode checks a candidate recovery code against stored SHA-256 hex hashes
// and returns the remaining slice with the matched hash removed.
func ConsumeRecoveryCode(code string, storedHashes []string) ([]string, bool) {
	norm := normalizeRecoveryCode(code)
	if len(norm) != 8 {
		return storedHashes, false
	}
	sum := sha256.Sum256([]byte("admin-hub-recovery-v1:" + norm))
	candHex := hex.EncodeToString(sum[:])

	matchIdx := -1
	for i, stored := range storedHashes {
		if len(stored) == len(candHex) && subtle.ConstantTimeCompare([]byte(stored), []byte(candHex)) == 1 {
			matchIdx = i
		}
	}
	if matchIdx < 0 {
		return storedHashes, false
	}
	next := make([]string, 0, len(storedHashes)-1)
	next = append(next, storedHashes[:matchIdx]...)
	next = append(next, storedHashes[matchIdx+1:]...)
	return next, true
}

func normalizeRecoveryCode(raw string) string {
	var b strings.Builder
	for _, r := range strings.ToUpper(strings.TrimSpace(raw)) {
		if r == '-' || r == ' ' || r == '\t' {
			continue
		}
		b.WriteRune(r)
	}
	return b.String()
}

func hashRecoveryCode(code string) string {
	sum := sha256.Sum256([]byte("admin-hub-recovery-v1:" + normalizeRecoveryCode(code)))
	return hex.EncodeToString(sum[:])
}
