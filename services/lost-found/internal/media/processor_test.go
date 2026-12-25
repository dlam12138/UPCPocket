package media

import (
	"bytes"
	"context"
	"encoding/base64"
	"errors"
	"image"
	"image/color"
	"image/jpeg"
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"
)

// makeJPEGWithFakeEXIF inserts a JPEG APP1 Exif segment right after SOI (FF D8).
func makeJPEGWithFakeEXIF(t *testing.T, w, h int) []byte {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			img.Set(x, y, color.RGBA{R: 19, G: 63, B: 98, A: 255})
		}
	}
	var buf bytes.Buffer
	if err := jpeg.Encode(&buf, img, &jpeg.Options{Quality: 90}); err != nil {
		t.Fatal(err)
	}
	raw := buf.Bytes()
	payload := append([]byte("Exif\x00\x00GPS_SECRET_MARKER_12345"), make([]byte, 8)...)
	segLen := len(payload) + 2
	app1 := []byte{0xFF, 0xE1, byte(segLen >> 8), byte(segLen & 0xFF)}
	app1 = append(app1, payload...)

	out := make([]byte, 0, len(raw)+len(app1))
	out = append(out, raw[:2]...) // SOI
	out = append(out, app1...)
	out = append(out, raw[2:]...)
	return out
}

func TestProcessorStripsEXIFAndResizes(t *testing.T) {
	dir := t.TempDir()
	proc, err := NewProcessor(Options{
		ImagesDir:            dir,
		MaxUploadBytes:       5 * 1024 * 1024,
		MaxEdgePx:            6000,
		MaxPixels:            25_000_000,
		FullMaxEdgePx:        1440,
		ThumbMaxEdgePx:       360,
		MaxConcurrentDecodes: 2,
		DiskQuotaBytes:       10 * 1024 * 1024,
	})
	if err != nil {
		t.Fatal(err)
	}

	raw := makeJPEGWithFakeEXIF(t, 2000, 1000)
	if !bytes.Contains(raw, []byte("GPS_SECRET_MARKER_12345")) {
		t.Fatal("fixture must contain EXIF marker")
	}

	processed, err := proc.ProcessUpload(context.Background(), raw)
	if err != nil {
		t.Fatalf("process failed: %v", err)
	}
	if processed.Width != 1440 || processed.Height != 720 {
		t.Fatalf("expected 1440x720, got %dx%d", processed.Width, processed.Height)
	}
	if bytes.Contains(processed.FullBytes, []byte("GPS_SECRET_MARKER_12345")) ||
		bytes.Contains(processed.FullBytes, []byte{0xFF, 0xE1}) {
		t.Fatal("expected APP1/EXIF marker to be completely stripped")
	}

	thumbCfg, _, err := image.DecodeConfig(bytes.NewReader(processed.ThumbBytes))
	if err != nil {
		t.Fatal(err)
	}
	if thumbCfg.Width != 360 || thumbCfg.Height != 180 {
		t.Fatalf("expected thumb 360x180, got %dx%d", thumbCfg.Width, thumbCfg.Height)
	}
}

func TestProcessorRejectsBadMagicBombSizeAndDecodesPNGWebP(t *testing.T) {
	dir := t.TempDir()
	proc, err := NewProcessor(Options{
		ImagesDir:      dir,
		MaxUploadBytes: 5 * 1024 * 1024,
		MaxEdgePx:      1000, // small limit to test bomb rejection quickly
		MaxPixels:      500_000,
		FullMaxEdgePx:  800,
		ThumbMaxEdgePx: 200,
		DiskQuotaBytes: 1024, // tiny quota for quota test
	})
	if err != nil {
		t.Fatal(err)
	}

	// Fake magic bytes rejected.
	if _, err := proc.ProcessUpload(context.Background(), []byte("not-really-an-image-payload")); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected ErrInvalid for fake magic, got %v", err)
	}

	// Oversized upload rejected.
	huge := make([]byte, 5*1024*1024+1)
	if _, err := proc.ProcessUpload(context.Background(), huge); !errors.Is(err, ErrTooLarge) {
		t.Fatalf("expected ErrTooLarge, got %v", err)
	}

	// Pixel bomb rejected by DecodeConfig without decoding full canvas.
	var bombBuf bytes.Buffer
	bombImg := image.NewNRGBA(image.Rect(0, 0, 1200, 200))
	if err := png.Encode(&bombBuf, bombImg); err != nil {
		t.Fatal(err)
	}
	if _, err := proc.ProcessUpload(context.Background(), bombBuf.Bytes()); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected ErrInvalid for oversized edge, got %v", err)
	}

	// Valid transparent PNG decoded and composited cleanly.
	var pngBuf bytes.Buffer
	transparent := image.NewNRGBA(image.Rect(0, 0, 200, 200))
	if err := png.Encode(&pngBuf, transparent); err != nil {
		t.Fatal(err)
	}
	pngOut, err := proc.ProcessUpload(context.Background(), pngBuf.Bytes())
	if err != nil {
		t.Fatalf("expected PNG to succeed, got %v", err)
	}

	// Valid 1x1 lossless WebP decoded cleanly.
	webpBytes, err := base64.StdEncoding.DecodeString("UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAfQ//73v/+BiOh/AAA=")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := proc.ProcessUpload(context.Background(), webpBytes); err != nil {
		t.Fatalf("expected WebP to succeed, got %v", err)
	}

	// Disk quota enforced.
	if _, err := proc.SaveBatch([]ProcessedImage{pngOut}, time.Now(), 100); !errors.Is(err, ErrQuotaFull) {
		t.Fatalf("expected ErrQuotaFull, got %v", err)
	}

	// Path traversal blocked.
	if _, _, err := proc.OpenSafe("../secret.txt"); err == nil {
		t.Fatal("expected traversal to be blocked")
	}

	// Orphan sweep removes old unreferenced files.
	orphanDir := filepath.Join(dir, "20261201")
	_ = os.MkdirAll(orphanDir, 0o700)
	orphanPath := filepath.Join(orphanDir, "orphan-full.jpg")
	_ = os.WriteFile(orphanPath, []byte("abc"), 0o600)
	oldTime := time.Now().Add(-2 * time.Hour)
	_ = os.Chtimes(orphanPath, oldTime, oldTime)
	removed, err := proc.SweepOrphans(map[string]struct{}{}, time.Hour, time.Now())
	if err != nil || removed != 1 {
		t.Fatalf("expected 1 orphan removed, got removed=%d err=%v", removed, err)
	}
}
