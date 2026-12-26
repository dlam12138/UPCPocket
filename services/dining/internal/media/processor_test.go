package media

import (
	"bytes"
	"context"
	"errors"
	"image"
	"image/color"
	"image/jpeg"
	"image/png"
	"testing"
	"time"
)

func makeTestPNG(w, h int) []byte {
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			img.Set(x, y, color.RGBA{R: 120, G: 180, B: 220, A: 255})
		}
	}
	var buf bytes.Buffer
	_ = png.Encode(&buf, img)
	return buf.Bytes()
}

func TestProcessorStripsEXIFAndRejectsBadImages(t *testing.T) {
	proc, err := NewProcessor(Options{
		RootDir:        t.TempDir(),
		MaxUploadBytes: 2 * 1024 * 1024,
		MaxEdgePx:      1000,
		MaxPixels:      500_000,
		FullMaxEdgePx:  640,
		ThumbMaxEdgePx: 180,
		DiskQuotaBytes: 10 * 1024 * 1024,
	})
	if err != nil {
		t.Fatalf("new processor: %v", err)
	}

	// Valid PNG re-encoded to JPEG with thumb.
	rawPNG := makeTestPNG(800, 400)
	got, err := proc.ProcessUpload(context.Background(), rawPNG, true)
	if err != nil {
		t.Fatalf("process png: %v", err)
	}
	if got.Width != 640 || got.Height != 320 || len(got.ThumbBytes) == 0 {
		t.Fatalf("unexpected dimensions/thumb: %dx%d thumb=%d", got.Width, got.Height, len(got.ThumbBytes))
	}

	// Reject fake magic bytes.
	if _, err := proc.ProcessUpload(context.Background(), []byte("not an image at all!!"), false); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected ErrInvalid for bad magic, got %v", err)
	}

	// Reject image exceeding max edge (bomb guard).
	huge := makeTestPNG(1100, 10)
	if _, err := proc.ProcessUpload(context.Background(), huge, false); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected ErrInvalid for oversized edge, got %v", err)
	}

	// Verify JPEG APP1/EXIF marker injected into input does not survive re-encoding.
	var jbuf bytes.Buffer
	_ = jpeg.Encode(&jbuf, image.NewRGBA(image.Rect(0, 0, 100, 100)), nil)
	jBytes := jbuf.Bytes()
	exifSeg := []byte{0xFF, 0xE1, 0x00, 0x0A, 'E', 'x', 'i', 'f', 0, 0, 'G', 'P'}
	withExif := append(append([]byte{}, jBytes[:2]...), append(exifSeg, jBytes[2:]...)...)
	clean, err := proc.ProcessUpload(context.Background(), withExif, false)
	if err != nil {
		t.Fatalf("process jpeg with exif: %v", err)
	}
	if bytes.Contains(clean.FullBytes, []byte("Exif")) {
		t.Fatal("re-encoded JPEG retained EXIF payload")
	}

	// Batch save + safe path traversal rejection + delete.
	stored, err := proc.SaveBatch([]ProcessedImage{got}, time.Unix(1_700_000_000, 0))
	if err != nil || len(stored) != 1 {
		t.Fatalf("save batch failed: %v", err)
	}
	if _, _, err := proc.OpenSafe("../secret"); err == nil {
		t.Fatal("expected path traversal blocked")
	}
	proc.DeleteRelPaths([]string{stored[0].StorageRelPath, stored[0].ThumbRelPath})
	if proc.UsedBytes() != 0 {
		t.Fatalf("expected 0 used bytes after delete, got %d", proc.UsedBytes())
	}
}
