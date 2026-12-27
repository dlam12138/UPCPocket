package edge

import (
	"crypto/tls"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"sync"
	"time"
)

type certEntry struct {
	certFile string
	keyFile  string
	certMod  time.Time
	keyMod   time.Time
	cert     *tls.Certificate
}

// CertStore serves SNI-matched TLS certificates and hot-reloads on SIGHUP or file mtime changes.
// On any reload error the previous valid certificate stays active.
type CertStore struct {
	logger *slog.Logger
	mu     sync.RWMutex
	byHost map[string]*certEntry
	paths  map[string]*certEntry // key: certFile + "\x00" + keyFile
}

func NewCertStore(routes []RouteConfig, logger *slog.Logger) (*CertStore, error) {
	if logger == nil {
		logger = slog.Default()
	}
	cs := &CertStore{
		logger: logger,
		byHost: make(map[string]*certEntry),
		paths:  make(map[string]*certEntry),
	}
	for _, r := range routes {
		pk := r.CertFile + "\x00" + r.KeyFile
		ent, ok := cs.paths[pk]
		if !ok {
			loaded, cMod, kMod, err := loadPair(r.CertFile, r.KeyFile)
			if err != nil {
				return nil, fmt.Errorf("load cert for %v: %w", r.Hosts, err)
			}
			ent = &certEntry{
				certFile: r.CertFile,
				keyFile:  r.KeyFile,
				certMod:  cMod,
				keyMod:   kMod,
				cert:     loaded,
			}
			cs.paths[pk] = ent
		}
		for _, h := range r.Hosts {
			cs.byHost[normalizeHost(h)] = ent
		}
	}
	return cs, nil
}

func NewCertStoreFromStatic(certsByHost map[string]*tls.Certificate, logger *slog.Logger) *CertStore {
	if logger == nil {
		logger = slog.Default()
	}
	cs := &CertStore{
		logger: logger,
		byHost: make(map[string]*certEntry, len(certsByHost)),
		paths:  make(map[string]*certEntry),
	}
	for h, c := range certsByHost {
		cs.byHost[normalizeHost(h)] = &certEntry{cert: c}
	}
	return cs
}

func (cs *CertStore) GetCertificate(hello *tls.ClientHelloInfo) (*tls.Certificate, error) {
	if hello == nil {
		return nil, errors.New("missing client hello")
	}
	host := normalizeHost(hello.ServerName)
	cs.mu.RLock()
	ent, ok := cs.byHost[host]
	cs.mu.RUnlock()
	if !ok || ent.cert == nil {
		return nil, fmt.Errorf("no certificate configured for server name %q", host)
	}
	return ent.cert, nil
}

// Reload reloads all certificates from disk. If force is false, only files whose mtime changed are reloaded.
func (cs *CertStore) Reload(force bool) {
	cs.mu.Lock()
	defer cs.mu.Unlock()
	for _, ent := range cs.paths {
		if ent.certFile == "" || ent.keyFile == "" {
			continue
		}
		cInfo, cErr := os.Stat(ent.certFile)
		kInfo, kErr := os.Stat(ent.keyFile)
		if cErr != nil || kErr != nil {
			cs.logger.Error("cert_stat_failed", "certFile", ent.certFile)
			continue
		}
		if !force && cInfo.ModTime().Equal(ent.certMod) && kInfo.ModTime().Equal(ent.keyMod) {
			continue
		}
		loaded, cMod, kMod, err := loadPair(ent.certFile, ent.keyFile)
		if err != nil {
			cs.logger.Error("cert_reload_failed", "certFile", ent.certFile)
			continue
		}
		ent.cert = loaded
		ent.certMod = cMod
		ent.keyMod = kMod
		cs.logger.Info("cert_reloaded", "certFile", ent.certFile)
	}
}

func loadPair(certFile, keyFile string) (*tls.Certificate, time.Time, time.Time, error) {
	cInfo, err := os.Stat(certFile)
	if err != nil {
		return nil, time.Time{}, time.Time{}, err
	}
	kInfo, err := os.Stat(keyFile)
	if err != nil {
		return nil, time.Time{}, time.Time{}, err
	}
	pair, err := tls.LoadX509KeyPair(certFile, keyFile)
	if err != nil {
		return nil, time.Time{}, time.Time{}, err
	}
	return &pair, cInfo.ModTime(), kInfo.ModTime(), nil
}
