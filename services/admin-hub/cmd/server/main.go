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

	adminhub "github.com/dlam12138/UPCPocket/services/admin-hub"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/config"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/httpapi"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/proxy"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/security"
	"github.com/dlam12138/UPCPocket/services/admin-hub/internal/store"
)

const version = "0.1.0"

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "usage: admin-hub-server <serve|bootstrap|reset-superadmin|reset-totp|gen-secret|version>")
		os.Exit(2)
	}
	switch os.Args[1] {
	case "version":
		fmt.Println("admin-hub-server", version)
	case "gen-secret":
		fmt.Println(security.RandomHex(32))
	case "bootstrap":
		runBootstrap(os.Args[2:])
	case "reset-superadmin":
		runResetSuperAdmin(os.Args[2:])
	case "reset-totp":
		runResetTOTP(os.Args[2:])
	case "serve":
		runServe()
	default:
		fmt.Fprintf(os.Stderr, "unknown command: %s\n", os.Args[1])
		os.Exit(2)
	}
}

func runBootstrap(args []string) {
	fs := flag.NewFlagSet("bootstrap", flag.ExitOnError)
	dataDir := fs.String("data-dir", "./data", "directory containing admin-hub.db")
	username := fs.String("username", "admin", "initial superadmin username")
	displayName := fs.String("display-name", "超级管理员", "initial superadmin display name")
	outputFile := fs.String("output-file", "", "optional 0600 file path to write initial password")
	_ = fs.Parse(args)

	ctx := context.Background()
	st, err := store.Open(ctx, filepath.Join(*dataDir, "admin-hub.db"))
	if err != nil {
		fatal(err)
	}
	defer func() { _ = st.Close() }()

	user, pw, created, err := st.EnsureSuperAdmin(ctx, *username, *displayName, time.Now().Unix())
	if err != nil {
		fatal(err)
	}
	if !created {
		fmt.Println("superadmin already exists; no changes made")
		return
	}
	content := fmt.Sprintf("username=%s\npassword=%s\n", user.Username, pw)
	if *outputFile != "" {
		if err := os.WriteFile(*outputFile, []byte(content), 0o600); err != nil {
			fatal(err)
		}
		fmt.Printf("created superadmin %s; initial credentials written to %s (0600)\n", user.Username, *outputFile)
		return
	}
	fmt.Print(content)
}

func runResetSuperAdmin(args []string) {
	fs := flag.NewFlagSet("reset-superadmin", flag.ExitOnError)
	dataDir := fs.String("data-dir", "./data", "directory containing admin-hub.db")
	username := fs.String("username", "admin", "superadmin username to reset")
	outputFile := fs.String("output-file", "", "optional 0600 file path to write reset password")
	_ = fs.Parse(args)

	ctx := context.Background()
	st, err := store.Open(ctx, filepath.Join(*dataDir, "admin-hub.db"))
	if err != nil {
		fatal(err)
	}
	defer func() { _ = st.Close() }()

	pw, err := st.ResetSuperAdminPassword(ctx, *username, time.Now().Unix())
	if err != nil {
		fatal(err)
	}
	content := fmt.Sprintf("username=%s\npassword=%s\n", *username, pw)
	if *outputFile != "" {
		if err := os.WriteFile(*outputFile, []byte(content), 0o600); err != nil {
			fatal(err)
		}
		fmt.Printf("reset superadmin %s; new temporary credentials written to %s (0600)\n", *username, *outputFile)
		return
	}
	fmt.Print(content)
}

func runResetTOTP(args []string) {
	fs := flag.NewFlagSet("reset-totp", flag.ExitOnError)
	dataDir := fs.String("data-dir", "./data", "directory containing admin-hub.db")
	username := fs.String("username", "", "admin username to reset TOTP 2FA")
	_ = fs.Parse(args)
	if *username == "" {
		fatal(fmt.Errorf("--username is required"))
	}
	ctx := context.Background()
	st, err := store.Open(ctx, filepath.Join(*dataDir, "admin-hub.db"))
	if err != nil {
		fatal(err)
	}
	defer func() { _ = st.Close() }()
	if err := st.ResetAdminTOTPByUsername(ctx, *username, time.Now().Unix()); err != nil {
		fatal(err)
	}
	fmt.Printf("reset TOTP 2FA and revoked all sessions for %s\n", *username)
}

func runServe() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, nil))
	cfg, err := config.Load()
	if err != nil {
		fatal(err)
	}
	ctx, cancel := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer cancel()

	st, err := store.Open(ctx, filepath.Join(cfg.DataDir, "admin-hub.db"))
	if err != nil {
		fatal(err)
	}
	defer func() { _ = st.Close() }()

	// Periodic session cleanup goroutine.
	go func() {
		ticker := time.NewTicker(30 * time.Minute)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case now := <-ticker.C:
				st.PruneExpiredSessions(ctx, now.Unix())
			}
		}
	}()

	srv := httpapi.NewServer(httpapi.ServerDeps{
		Config:     cfg,
		Store:      st,
		Proxy:      proxy.NewClient(cfg.UpstreamTimeout, cfg.SummaryTimeout, cfg.MaxProxyBodyBytes),
		IPHasher:   security.NewIPHasher(cfg.IPHashSecret),
		LoginGuard: security.NewLoginGuard(5, 10*time.Minute),
		StaticFS:   adminhub.HubFS,
		Logger:     logger,
	})
	httpSrv := &http.Server{
		Addr:              cfg.ListenAddr,
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	go func() {
		logger.Info("admin_hub_listening", "addr", cfg.ListenAddr, "modules", len(cfg.Modules))
		if err := httpSrv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			fatal(err)
		}
	}()

	<-ctx.Done()
	shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer shutdownCancel()
	_ = httpSrv.Shutdown(shutdownCtx)
}

func fatal(err error) {
	fmt.Fprintf(os.Stderr, "error: %v\n", err)
	os.Exit(1)
}
