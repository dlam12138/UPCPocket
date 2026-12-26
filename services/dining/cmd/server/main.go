package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining"
	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/httpapi"
	"github.com/dlam12138/UPCPocket/services/dining/internal/mailer"
	"github.com/dlam12138/UPCPocket/services/dining/internal/media"
	"github.com/dlam12138/UPCPocket/services/dining/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/dining/internal/notify"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

const serviceVersion = "0.1.0"

func main() {
	if len(os.Args) > 1 {
		switch os.Args[1] {
		case "version":
			fmt.Println("dining-server", serviceVersion)
			return
		case "gen-secret":
			fmt.Println(security.RandomHex(32))
			return
		case "hash-password":
			runHashPassword()
			return
		case "import-seed":
			if err := runImportSeed(os.Args[2:]); err != nil {
				fmt.Fprintf(os.Stderr, "import-seed failed: %v\n", err)
				os.Exit(1)
			}
			return
		default:
			fmt.Fprintf(os.Stderr, "unknown command: %s\n", os.Args[1])
			os.Exit(2)
		}
	}

	if err := runServer(); err != nil {
		fmt.Fprintf(os.Stderr, "server error: %v\n", err)
		os.Exit(1)
	}
}

func runHashPassword() {
	sc := bufio.NewScanner(os.Stdin)
	if !sc.Scan() {
		fmt.Fprintln(os.Stderr, "expected password on stdin")
		os.Exit(1)
	}
	hash, err := security.HashPassword(strings.TrimRight(sc.Text(), "\r\n"))
	if err != nil {
		fmt.Fprintf(os.Stderr, "hash error: %v\n", err)
		os.Exit(1)
	}
	fmt.Println(hash)
}

func runImportSeed(args []string) error {
	fs := flag.NewFlagSet("import-seed", flag.ContinueOnError)
	seedDir := fs.String("dir", "", "Directory containing seed.json and photos/")
	dataDir := fs.String("data-dir", "", "Override DATA_DIR (defaults to env DATA_DIR or ./data)")
	if err := fs.Parse(args); err != nil {
		return err
	}
	if strings.TrimSpace(*seedDir) == "" {
		return errors.New("--dir is required")
	}
	dir := strings.TrimSpace(*dataDir)
	if dir == "" {
		dir = strings.TrimSpace(os.Getenv("DATA_DIR"))
	}
	if dir == "" {
		dir = config.DefaultDataDir
	}

	seedBytes, err := os.ReadFile(filepath.Join(*seedDir, "seed.json"))
	if err != nil {
		return fmt.Errorf("read seed.json: %w", err)
	}
	var seed store.SeedBundle
	if err := json.Unmarshal(seedBytes, &seed); err != nil {
		return fmt.Errorf("parse seed.json: %w", err)
	}

	st, err := store.Open(filepath.Join(dir, "dining.db"))
	if err != nil {
		return err
	}
	defer func() { _ = st.Close() }()

	catMedia, err := media.NewProcessor(media.Options{
		RootDir:              filepath.Join(dir, "catalog-photos"),
		MaxUploadBytes:       config.DefaultMaxImageUploadBytes,
		MaxEdgePx:            config.DefaultMaxImageEdgePx,
		MaxPixels:            config.DefaultMaxImagePixels,
		FullMaxEdgePx:        config.DefaultFullImageMaxEdgePx,
		ThumbMaxEdgePx:       config.DefaultThumbImageMaxEdgePx,
		MaxConcurrentDecodes: config.DefaultMaxConcurrentDecodes,
		DiskQuotaBytes:       config.DefaultCatalogDiskQuotaBytes,
	})
	if err != nil {
		return err
	}

	ctx := context.Background()
	now := time.Now().Unix()
	photoByStall := make(map[string]store.CatalogPhotoRecord, len(seed.Stalls))
	reused := 0
	stored := 0

	for _, stall := range seed.Stalls {
		if stall.CoverPhotoFile == "" {
			continue
		}
		cleanRel := filepath.Clean(filepath.FromSlash(stall.CoverPhotoFile))
		if filepath.IsAbs(cleanRel) || strings.HasPrefix(cleanRel, "..") {
			return fmt.Errorf("invalid coverPhotoFile for %s", stall.ID)
		}
		raw, err := os.ReadFile(filepath.Join(*seedDir, cleanRel))
		if err != nil {
			return fmt.Errorf("read cover photo for %s: %w", stall.ID, err)
		}
		processed, err := catMedia.ProcessUpload(ctx, raw, false)
		if err != nil {
			return fmt.Errorf("process cover photo for %s: %w", stall.ID, err)
		}
		if existing, ok, err := st.FindCatalogPhotoBySHA256(ctx, processed.SHA256); err == nil && ok {
			photoByStall[stall.ID] = existing
			reused++
			continue
		}
		rel, err := catMedia.SaveSingle(processed)
		if err != nil {
			return fmt.Errorf("save cover photo for %s: %w", stall.ID, err)
		}
		rec := store.CatalogPhotoRecord{
			ID:             processed.ID,
			SHA256:         processed.SHA256,
			Width:          processed.Width,
			Height:         processed.Height,
			SizeBytes:      int64(len(processed.FullBytes)),
			StorageRelPath: rel,
			CreatedAt:      now,
		}
		photoByStall[stall.ID] = rec
		stored++
	}

	if err := st.ImportCatalogSeed(ctx, seed, photoByStall, now); err != nil {
		return err
	}
	dishTotal := 0
	for _, s := range seed.Stalls {
		dishTotal += len(s.Dishes)
	}
	fmt.Printf("imported seed: campuses=%d canteens=%d floors=%d stalls=%d dishes=%d photos_new=%d photos_reused=%d\n",
		len(seed.Campuses), len(seed.Canteens), len(seed.Floors), len(seed.Stalls), dishTotal, stored, reused)
	return nil
}

func runServer() error {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	cfg, err := config.LoadFromEnv()
	if err != nil {
		return err
	}

	st, err := store.Open(filepath.Join(cfg.DataDir, "dining.db"))
	if err != nil {
		return err
	}
	defer func() { _ = st.Close() }()

	catMedia, err := media.NewProcessor(media.Options{
		RootDir:              filepath.Join(cfg.DataDir, "catalog-photos"),
		MaxUploadBytes:       cfg.MaxImageUploadBytes,
		MaxEdgePx:            cfg.MaxImageEdgePx,
		MaxPixels:            cfg.MaxImagePixels,
		FullMaxEdgePx:        cfg.FullImageMaxEdgePx,
		ThumbMaxEdgePx:       cfg.ThumbImageMaxEdgePx,
		MaxConcurrentDecodes: cfg.MaxConcurrentDecodes,
		DiskQuotaBytes:       cfg.CatalogDiskQuota,
	})
	if err != nil {
		return err
	}
	revMedia, err := media.NewProcessor(media.Options{
		RootDir:              filepath.Join(cfg.DataDir, "review-images"),
		MaxUploadBytes:       cfg.MaxImageUploadBytes,
		MaxEdgePx:            cfg.MaxImageEdgePx,
		MaxPixels:            cfg.MaxImagePixels,
		FullMaxEdgePx:        cfg.FullImageMaxEdgePx,
		ThumbMaxEdgePx:       cfg.ThumbImageMaxEdgePx,
		MaxConcurrentDecodes: cfg.MaxConcurrentDecodes,
		DiskQuotaBytes:       cfg.ReviewDiskQuota,
	})
	if err != nil {
		return err
	}

	matcher, blockCnt, reviewCnt, err := moderation.NewTextMatcherWithBuiltInLexicon()
	if err != nil {
		return err
	}
	if words, err := st.ListBlockedWords(context.Background()); err == nil {
		matcher.Replace(words)
	}

	notifier := notify.NewNotifier(cfg.WebhookURL, cfg.WebhookFormat, cfg.WebhookCooldown)
	defer notifier.Close()

	alertFn := notifier.Send
	imageMod := moderation.NewGuardedImageModerator(moderation.BuildModerator(cfg), st, alertFn)
	guardedMailer := mailer.NewGuardedMailer(mailer.BuildMailer(cfg), st, alertFn)

	apiSrv := httpapi.NewServer(httpapi.ServerDeps{
		Config:        cfg,
		Store:         st,
		CatalogMedia:  catMedia,
		ReviewMedia:   revMedia,
		TextMatcher:   matcher,
		ImageMod:      imageMod,
		Mailer:        guardedMailer,
		Notifier:      notifier,
		AdminFS:       dining.AdminFS,
		Logger:        logger,
		IPHasher:      security.NewIPHasher(cfg.IPHashSecret),
		EmailHasher:   security.NewEmailHasher(cfg.EmailHashSecret),
		OTPHasher:     security.NewOTPHasher(cfg.OTPHashSecret),
		PoW:           security.NewPoWManager(cfg.PoWSigningSecret, 2*time.Minute),
		RateLimiter:   security.NewRateLimiter(16384),
		AdminGuard:    security.NewLoginGuard(5, 15*time.Minute),
		AdminSessions: security.NewSessionStore(cfg.AdminSessionIdleTTL, cfg.AdminSessionMaxTTL),
	})

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	go runCleanupLoop(ctx, logger, cfg.CleanupInterval, st, revMedia)

	httpSrv := &http.Server{
		Addr:              cfg.ListenAddr,
		Handler:           apiSrv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      30 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	logger.Info("dining_server_starting",
		"version", serviceVersion,
		"addr", cfg.ListenAddr,
		"mailer", guardedMailer.ProviderName(),
		"imageMod", imageMod.BackendName(),
		"blockWords", blockCnt,
		"reviewWords", reviewCnt,
	)

	errCh := make(chan error, 1)
	go func() {
		if err := httpSrv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			errCh <- err
		}
		close(errCh)
	}()

	select {
	case err := <-errCh:
		return err
	case <-ctx.Done():
	}

	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	return httpSrv.Shutdown(shutdownCtx)
}

func runCleanupLoop(ctx context.Context, logger *slog.Logger, interval time.Duration, st *store.Store, revMedia *media.Processor) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			now := time.Now()
			res, err := st.RunCleanup(ctx, now.Unix())
			if err != nil {
				logger.Warn("cleanup_failed")
				continue
			}
			refs, err := st.ActiveReviewImageRelPaths(ctx)
			swept := 0
			if err == nil {
				swept, _ = revMedia.SweepOrphans(refs, time.Hour, now)
			}
			logger.Info("cleanup_done",
				"otps", res.ExpiredOTPs,
				"sessions", res.ExpiredSessions,
				"bans", res.ExpiredBans,
				"modCache", res.ExpiredModCache,
				"auditLogs", res.OldAuditLogs,
				"orphans", swept,
			)
		}
	}
}
