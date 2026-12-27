package main

import (
	"context"
	"flag"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"

	courseeval "github.com/dlam12138/UPCPocket/services/course-eval"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/authclient"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/catalog"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/config"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/httpapi"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/moderation"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/notify"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/security"
	"github.com/dlam12138/UPCPocket/services/course-eval/internal/store"
)

const serviceVersion = "1.0.0"

func main() {
	if len(os.Args) > 1 {
		switch os.Args[1] {
		case "version":
			fmt.Println("course-eval-server", serviceVersion)
			return
		case "gen-secret":
			s, err := security.GenerateSecretHex(32)
			if err != nil {
				fmt.Fprintln(os.Stderr, err)
				os.Exit(1)
			}
			fmt.Println(s)
			return
		case "import-seed":
			runImportSeed(os.Args[2:])
			return
		}
	}
	runServer()
}

func runImportSeed(args []string) {
	fs := flag.NewFlagSet("import-seed", flag.ExitOnError)
	dir := fs.String("dir", "", "path to release JSON directory (colleges/terms/teachers/courses/course-offerings)")
	source := fs.String("source", "manual-release", "batch source label")
	dataDir := fs.String("data-dir", "", "override DATA_DIR")
	_ = fs.Parse(args)
	if *dir == "" {
		fmt.Fprintln(os.Stderr, "usage: course-eval-server import-seed --dir <path> [--data-dir <dir>] [--source <label>]")
		os.Exit(1)
	}
	baseDir := *dataDir
	if baseDir == "" {
		baseDir = os.Getenv("DATA_DIR")
	}
	if baseDir == "" {
		baseDir = config.DefaultDataDir
	}
	st, err := store.Open(filepath.Join(baseDir, "course-eval.db"))
	if err != nil {
		fmt.Fprintf(os.Stderr, "open db: %v\n", err)
		os.Exit(1)
	}
	defer func() { _ = st.Close() }()

	sum, err := st.ImportSeedDir(context.Background(), *dir, *source, time.Now().Unix())
	if err != nil {
		fmt.Fprintf(os.Stderr, "import seed failed: %v\n", err)
		os.Exit(1)
	}
	fmt.Printf("imported: colleges=%d terms=%d teachers=%d courses=%d offerings=%d pinnedSkipped=%d removedSkipped=%d batches=%d\n",
		sum.Colleges, sum.Terms, sum.Teachers, sum.Courses, sum.Offerings, sum.PinnedSkipped, sum.RemovedSkipped, sum.BatchesRecorded)
}

func runServer() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	cfg, err := config.LoadFromEnv()
	if err != nil {
		logger.Error("config_error", "error", err.Error())
		os.Exit(1)
	}

	st, err := store.Open(filepath.Join(cfg.DataDir, "course-eval.db"))
	if err != nil {
		logger.Error("db_open_error", "error", err.Error())
		os.Exit(1)
	}
	defer func() { _ = st.Close() }()

	catLoader := catalog.NewLoader(st)
	snap, err := catLoader.Reload(context.Background())
	if err != nil {
		logger.Error("catalog_load_error", "error", err.Error())
		os.Exit(1)
	}

	matcher, blockCnt, reviewCnt, err := moderation.NewTextMatcherWithBuiltInLexicon()
	if err != nil {
		logger.Error("lexicon_load_error", "error", err.Error())
		os.Exit(1)
	}
	if words, werr := st.ListBlockedWords(context.Background()); werr == nil {
		matcher.Replace(words)
	}

	notifier := notify.NewNotifier(cfg.WebhookURL, cfg.WebhookFormat, cfg.WebhookCooldown)
	defer notifier.Close()

	authClient := authclient.NewHTTPVerifier(cfg.AuthIntrospectURL, cfg.CommunityAuthSecret, cfg.AuthCacheTTL, cfg.AuthTimeout)
	srv := httpapi.NewServer(httpapi.ServerDeps{
		Config:      cfg,
		Store:       st,
		Catalog:     catLoader,
		Auth:        authClient,
		TextMatcher: matcher,
		Notifier:    notifier,
		HubPanelFS:  courseeval.HubPanelFS,
		Logger:      logger,
		IPHasher:    security.NewIPHasher(cfg.IPHashSecret),
		RateLimiter: security.NewRateLimiter(8192),
	})

	httpSrv := &http.Server{
		Addr:              cfg.ListenAddr,
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    64 << 10,
	}

	go func() {
		logger.Info("course_eval_started",
			"addr", cfg.ListenAddr,
			"teachers", len(snap.Teachers),
			"blockLexicon", blockCnt,
			"reviewLexicon", reviewCnt,
		)
		if err := httpSrv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logger.Error("server_error", "error", err.Error())
			os.Exit(1)
		}
	}()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, syscall.SIGINT, syscall.SIGTERM)
	<-sigCh
	logger.Info("course_eval_shutting_down")
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	_ = httpSrv.Shutdown(ctx)
}
