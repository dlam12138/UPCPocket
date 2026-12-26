package security

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"errors"
	"fmt"
	"io"
	"strconv"
	"strings"
	"sync"
	"time"

	"golang.org/x/crypto/argon2"
)

const (
	AdminSessionCookieName = "dining_admin_session"
	maxAdminSessions       = 64

	adminArgonMemory      uint32 = 64 * 1024
	userArgonMemory       uint32 = 32 * 1024
	defaultArgonIter      uint32 = 3
	defaultArgonParallel  uint8  = 1
	defaultArgonSaltLen          = 16
	defaultArgonKeyLen    uint32 = 32
)

// argonSem bounds concurrent Argon2id derivations so login bursts cannot exhaust 2 GiB host RAM.
var argonSem = make(chan struct{}, 4)

func acquireArgon() func() {
	argonSem <- struct{}{}
	return func() { <-argonSem }
}

// HashPassword produces an Argon2id PHC string using admin-grade parameters (64 MiB).
func HashPassword(password string) (string, error) {
	if len(password) < 8 {
		return "", errors.New("password must be at least 8 characters")
	}
	return hashWithParams(password, adminArgonMemory, defaultArgonIter, defaultArgonParallel)
}

// HashUserPassword produces an Argon2id PHC string tuned for co-hosted 2 GiB servers (32 MiB).
func HashUserPassword(password string) (string, error) {
	if len(password) < 8 || len(password) > 72 {
		return "", errors.New("password length must be 8..72 bytes")
	}
	return hashWithParams(password, userArgonMemory, defaultArgonIter, defaultArgonParallel)
}

func hashWithParams(password string, memory, iterations uint32, parallelism uint8) (string, error) {
	release := acquireArgon()
	defer release()
	salt := make([]byte, defaultArgonSaltLen)
	if _, err := io.ReadFull(rand.Reader, salt); err != nil {
		return "", err
	}
	key := argon2.IDKey([]byte(password), salt, iterations, memory, parallelism, defaultArgonKeyLen)
	b64Salt := base64.RawStdEncoding.EncodeToString(salt)
	b64Key := base64.RawStdEncoding.EncodeToString(key)
	return fmt.Sprintf("$argon2id$v=%d$m=%d,t=%d,p=%d$%s$%s",
		argon2.Version, memory, iterations, parallelism, b64Salt, b64Key), nil
}

// VerifyPassword compares a plaintext password against any valid Argon2id PHC string in constant time.
func VerifyPassword(password, encodedHash string) bool {
	parts := strings.Split(encodedHash, "$")
	if len(parts) != 6 || parts[0] != "" || parts[1] != "argon2id" {
		return false
	}
	var version int
	if _, err := fmt.Sscanf(parts[2], "v=%d", &version); err != nil || version != argon2.Version {
		return false
	}
	var memory, iterations uint32
	var parallelism uint8
	params := strings.Split(parts[3], ",")
	if len(params) != 3 {
		return false
	}
	for _, p := range params {
		k, v, ok := splitTwo(p, '=')
		if !ok {
			return false
		}
		n, err := strconv.ParseUint(v, 10, 32)
		if err != nil {
			return false
		}
		switch k {
		case "m":
			memory = uint32(n)
		case "t":
			iterations = uint32(n)
		case "p":
			if n == 0 || n > 16 {
				return false
			}
			parallelism = uint8(n)
		default:
			return false
		}
	}
	if memory < 8*1024 || memory > 256*1024 || iterations < 1 || iterations > 10 || parallelism < 1 {
		return false
	}
	salt, err := base64.RawStdEncoding.DecodeString(parts[4])
	if err != nil || len(salt) < 8 {
		return false
	}
	expected, err := base64.RawStdEncoding.DecodeString(parts[5])
	if err != nil || len(expected) < 16 {
		return false
	}
	release := acquireArgon()
	defer release()
	actual := argon2.IDKey([]byte(password), salt, iterations, memory, parallelism, uint32(len(expected)))
	return subtle.ConstantTimeCompare(actual, expected) == 1
}

// DummyVerifyUserPassword executes a constant-cost Argon2id check when a login email does not exist.
func DummyVerifyUserPassword(password string) {
	const dummy = "$argon2id$v=19$m=32768,t=3,p=1$AAAAAAAAAAAAAAAAAAAAAA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
	_ = VerifyPassword(password, dummy)
}

type AdminSession struct {
	ID         string
	Username   string
	CSRFToken  string
	CreatedAt  time.Time
	LastActive time.Time
	ExpiresAt  time.Time
}

type SessionStore struct {
	mu       sync.Mutex
	sessions map[string]*AdminSession
	idleTTL  time.Duration
	maxTTL   time.Duration
	nowFn    func() time.Time
}

func NewSessionStore(idleTTL, maxTTL time.Duration) *SessionStore {
	if idleTTL <= 0 {
		idleTTL = 2 * time.Hour
	}
	if maxTTL < idleTTL {
		maxTTL = 12 * time.Hour
	}
	return &SessionStore{
		sessions: make(map[string]*AdminSession),
		idleTTL:  idleTTL,
		maxTTL:   maxTTL,
		nowFn:    time.Now,
	}
}

func (s *SessionStore) SetClock(nowFn func() time.Time) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.nowFn = nowFn
}

func (s *SessionStore) Create(username string) AdminSession {
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.nowFn()
	s.pruneLocked(now)
	if len(s.sessions) >= maxAdminSessions {
		var oldestID string
		var oldestTime time.Time
		for id, sess := range s.sessions {
			if oldestID == "" || sess.LastActive.Before(oldestTime) {
				oldestID = id
				oldestTime = sess.LastActive
			}
		}
		if oldestID != "" {
			delete(s.sessions, oldestID)
		}
	}
	sess := &AdminSession{
		ID:         GenerateSessionToken(),
		Username:   username,
		CSRFToken:  RandomHex(24),
		CreatedAt:  now,
		LastActive: now,
		ExpiresAt:  now.Add(s.maxTTL),
	}
	s.sessions[sess.ID] = sess
	return *sess
}

func (s *SessionStore) Get(id string) (AdminSession, bool) {
	if id == "" {
		return AdminSession{}, false
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.nowFn()
	sess, ok := s.sessions[id]
	if !ok {
		return AdminSession{}, false
	}
	if now.After(sess.ExpiresAt) || now.Sub(sess.LastActive) > s.idleTTL {
		delete(s.sessions, id)
		return AdminSession{}, false
	}
	sess.LastActive = now
	return *sess, true
}

func (s *SessionStore) Delete(id string) {
	if id == "" {
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.sessions, id)
}

func (s *SessionStore) VerifyCSRF(sess AdminSession, token string) bool {
	if token == "" || sess.CSRFToken == "" {
		return false
	}
	return subtle.ConstantTimeCompare([]byte(sess.CSRFToken), []byte(token)) == 1
}

func (s *SessionStore) pruneLocked(now time.Time) {
	for id, sess := range s.sessions {
		if now.After(sess.ExpiresAt) || now.Sub(sess.LastActive) > s.idleTTL {
			delete(s.sessions, id)
		}
	}
}
