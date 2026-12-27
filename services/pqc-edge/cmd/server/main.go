package main

import (
	"context"
	"flag"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/dlam12138/UPCPocket/services/pqc-edge/internal/edge"
)

const version = "1.0.0"

func main() {
	if len(os.Args) > 1 && os.Args[1] == "version" {
		fmt.Println("pqc-edge-server", version)
		return
	}
	cfgPath := flag.String("config", "/etc/upcpocket-pqc-edge/routes.json", "path to routes JSON config")
	flag.Parse()

	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	cfg, err := edge.LoadConfig(*cfgPath)
	if err != nil {
		logger.Error("config_error", "error", err.Error())
		os.Exit(1)
	}
	certs, err := edge.NewCertStore(cfg.Routes, logger)
	if err != nil {
		logger.Error("cert_init_error", "error", err.Error())
		os.Exit(1)
	}
	srv, err := edge.NewServer(cfg, logger)
	if err != nil {
		logger.Error("server_init_error", "error", err.Error())
		os.Exit(1)
	}

	httpSrv := &http.Server{
		Addr:              cfg.HTTPAddr,
		Handler:           srv.HTTPHandler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    32 << 10,
	}
	httpsSrv := &http.Server{
		Addr:              cfg.HTTPSAddr,
		Handler:           srv.HTTPSHandler(),
		TLSConfig:         edge.BuildTLSConfig(certs),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    64 << 10,
	}

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	// Hot-reload certificates on SIGHUP.
	hupCh := make(chan os.Signal, 1)
	signal.Notify(hupCh, syscall.SIGHUP)
	go func() {
		ticker := time.NewTicker(60 * time.Second)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-hupCh:
				certs.Reload(true)
			case <-ticker.C:
				certs.Reload(false)
			}
		}
	}()

	go func() {
		logger.Info("pqc_edge_http_started", "addr", cfg.HTTPAddr)
		if err := httpSrv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logger.Error("http_listen_error", "error", err.Error())
			os.Exit(1)
		}
	}()
	go func() {
		logger.Info("pqc_edge_https_started", "addr", cfg.HTTPSAddr, "preferredFirstCurve", edge.PreferredCurves[0].String())
		if err := httpsSrv.ListenAndServeTLS("", ""); err != nil && err != http.ErrServerClosed {
			logger.Error("https_listen_error", "error", err.Error())
			os.Exit(1)
		}
	}()

	<-ctx.Done()
	logger.Info("pqc_edge_shutting_down")
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	_ = httpsSrv.Shutdown(shutdownCtx)
	_ = httpSrv.Shutdown(shutdownCtx)
}
