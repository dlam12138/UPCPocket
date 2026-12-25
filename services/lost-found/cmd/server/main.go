package main

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/config"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/httpapi"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/media"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/notify"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/store"
)

func main() {
	if len(os.Args) > 1 {
		switch os.Args[1] {
		case "gen-secret":
			fmt.Println(security.RandomHex(32))
			return
		case "hash-password":
			reader := bufio.NewReader(os.Stdin)
			line, err := reader.ReadString('\n')
			if err != nil && line == "" {
				fmt.Fprintln(os.Stderr, "failed to read password from stdin")
				os.Exit(1)
			}
			password := strings.TrimRight(line, "\r\n")
			hash, err := security.HashPassword(password)
			if err != nil {
				fmt.Fprintf(os.Stderr, "hash error: %v\n", err)
				os.Exit(1)
			}
			fmt.Println(hash)
			return
		case "version":
			fmt.Println("upcpocket-lost-found 0.1.0")
			return
		}
	}

	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	if err := runServer(logger); err != nil {
		logger.Error("server_fatal", "err", err.Error())
		os.Exit(1)
	}
}

func runServer(logger *slog.Logger) error {
	cfg, err := config.Load()
	if err != nil {
		return err
	}

	dbPath := filepath.Join(cfg.DataDir, "lostfound.db")
	st, err := store.Open(dbPath)
	if err != nil {
		return err
	}
	defer st.Close()

	imagesDir := filepath.Join(cfg.DataDir, "images")
	proc, err := media.NewProcessor(media.Options{
		ImagesDir:            imagesDir,
		MaxUploadBytes:       cfg.MaxImageUploadBytes,
		MaxEdgePx:            cfg.MaxImageEdgePx,
		MaxPixels:            cfg.MaxImagePixels,
		FullMaxEdgePx:        cfg.FullImageMaxEdgePx,
		ThumbMaxEdgePx:       cfg.ThumbImageMaxEdgePx,
		MaxConcurrentDecodes: cfg.MaxConcurrentDecodes,
		DiskQuotaBytes:       cfg.DiskQuotaBytes,
	})
	if err != nil {
		return err
	}

	notifier := notify.NewNotifier(cfg.WebhookURL, cfg.WebhookFormat, cfg.WebhookCooldown)
	defer notifier.Close()

	textMod, baseBlockCount, baseReviewCount, err := moderation.NewTextMatcherWithBuiltInLexicon()
	if err != nil {
		return err
	}
	imageMod := moderation.NewGuardedImageModerator(
		moderation.BuildModerator(cfg),
		st,
		notifier.Send,
	)

	srv := httpapi.NewServer(httpapi.Dependencies{
		Config:     cfg,
		Store:      st,
		Media:      proc,
		TextMod:    textMod,
		ImageMod:   imageMod,
		PoW:        security.NewPoWManager(cfg.PoWSigningSecret, config.DefaultPoWChallengeTTL),
		IPHasher:   security.NewIPHasher(cfg.IPHashSecret),
		Limiter:    security.NewRateLimiter(16384),
		LoginGuard: security.NewLoginGuard(5, 15*time.Minute),
		Sessions:   security.NewSessionStore(cfg.AdminSessionIdleTTL, cfg.AdminSessionMaxTTL),
		Notifier:   notifier,
		Logger:     logger,
	})

	if err := srv.ReloadBlockedWords(context.Background()); err != nil {
		return err
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	// Run one cleanup pass at startup, then periodically.
	runCleanupPass(ctx, st, proc, logger, false)
	go cleanupLoop(ctx, cfg.CleanupInterval, st, proc, logger)

	httpServer := &http.Server{
		Addr:              cfg.ListenAddr,
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       20 * time.Second,
		WriteTimeout:      20 * time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    16 * 1024,
	}

	errCh := make(chan error, 1)
	go func() {
		logger.Info("server_starting",
			"addr", cfg.ListenAddr,
			"moderationProvider", cfg.ModerationProvider,
			"baseBlockWords", baseBlockCount,
			"baseReviewWords", baseReviewCount,
			"retentionDays", cfg.RetentionDays,
			"diskUsedBytes", proc.UsedBytes(),
		)
		if err := httpServer.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			errCh <- err
		}
		close(errCh)
	}()

	select {
	case err := <-errCh:
		return err
	case <-ctx.Done():
		logger.Info("server_shutting_down")
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		return httpServer.Shutdown(shutdownCtx)
	}
}

func cleanupLoop(ctx context.Context, interval time.Duration, st *store.Store, proc *media.Processor, logger *slog.Logger) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()
	lastOrphanSweep := time.Now()
	for {
		select {
		case <-ctx.Done():
			return
		case now := <-ticker.C:
			sweep := now.Sub(lastOrphanSweep) >= 24*time.Hour
			runCleanupPass(ctx, st, proc, logger, sweep)
			if sweep {
				lastOrphanSweep = now
			}
		}
	}
}

func runCleanupPass(ctx context.Context, st *store.Store, proc *media.Processor, logger *slog.Logger, sweepOrphans bool) {
	now := time.Now()
	res, err := st.RunCleanup(ctx, now.Unix())
	if err != nil {
		logger.Error("cleanup_failed", "err", err.Error())
		return
	}
	if len(res.DeletedPaths) > 0 {
		proc.DeleteRelPaths(res.DeletedPaths)
	}
	orphansRemoved := 0
	if sweepOrphans {
		if refs, err := st.AllReferencedImagePaths(ctx); err == nil {
			if n, err := proc.SweepOrphans(refs, time.Hour, now); err == nil {
				orphansRemoved = n
			}
		}
	}
	if res.DeletedPosts > 0 || len(res.DeletedPaths) > 0 || orphansRemoved > 0 {
		logger.Info("cleanup_completed",
			"deletedPosts", res.DeletedPosts,
			"deletedFiles", len(res.DeletedPaths),
			"deletedCache", res.DeletedCache,
			"deletedBans", res.DeletedBans,
			"orphansRemoved", orphansRemoved,
		)
	}
}
