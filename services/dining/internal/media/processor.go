package media

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"image"
	"image/color"
	"image/jpeg"
	_ "image/png"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"golang.org/x/image/draw"
	_ "golang.org/x/image/webp"
)

var (
	ErrTooLarge  = errors.New("image too large")
	ErrInvalid   = errors.New("invalid image")
	ErrQuotaFull = errors.New("storage quota exceeded")
)

const (
	fullJPEGQuality  = 82
	thumbJPEGQuality = 78
)

type Options struct {
	RootDir              string
	MaxUploadBytes       int64
	MaxEdgePx            int
	MaxPixels            int
	FullMaxEdgePx        int
	ThumbMaxEdgePx       int
	MaxConcurrentDecodes int
	DiskQuotaBytes       int64
}

type ProcessedImage struct {
	ID         string
	SHA256     string
	MimeType   string
	Width      int
	Height     int
	FullBytes  []byte
	ThumbBytes []byte
}

type StoredImage struct {
	Processed      ProcessedImage
	StorageRelPath string
	ThumbRelPath   string
}

type Processor struct {
	opts      Options
	sem       chan struct{}
	usedBytes atomic.Int64
}

func NewProcessor(opts Options) (*Processor, error) {
	if opts.MaxConcurrentDecodes < 1 {
		opts.MaxConcurrentDecodes = 2
	}
	if opts.MaxUploadBytes <= 0 {
		opts.MaxUploadBytes = 5 * 1024 * 1024
	}
	if opts.MaxEdgePx <= 0 {
		opts.MaxEdgePx = 6000
	}
	if opts.MaxPixels <= 0 {
		opts.MaxPixels = 25_000_000
	}
	if opts.FullMaxEdgePx <= 0 {
		opts.FullMaxEdgePx = 1440
	}
	if opts.ThumbMaxEdgePx <= 0 {
		opts.ThumbMaxEdgePx = 360
	}
	if err := os.MkdirAll(opts.RootDir, 0o700); err != nil {
		return nil, fmt.Errorf("create media dir: %w", err)
	}
	p := &Processor{
		opts: opts,
		sem:  make(chan struct{}, opts.MaxConcurrentDecodes),
	}
	if _, err := p.RecalculateDiskUsage(); err != nil {
		return nil, err
	}
	return p, nil
}

func (p *Processor) QuotaBytes() int64 { return p.opts.DiskQuotaBytes }

func (p *Processor) UsedBytes() int64 {
	v := p.usedBytes.Load()
	if v < 0 {
		return 0
	}
	return v
}

func (p *Processor) RecalculateDiskUsage() (int64, error) {
	var total int64
	err := filepath.WalkDir(p.opts.RootDir, func(_ string, d fs.DirEntry, err error) error {
		if err != nil {
			if errors.Is(err, os.ErrNotExist) {
				return nil
			}
			return err
		}
		if d.IsDir() {
			return nil
		}
		info, err := d.Info()
		if err != nil {
			return nil
		}
		total += info.Size()
		return nil
	})
	if err != nil {
		return 0, err
	}
	p.usedBytes.Store(total)
	return total, nil
}

func (p *Processor) CheckQuota(neededBytes int64) bool {
	return p.UsedBytes()+neededBytes <= p.opts.DiskQuotaBytes
}

func HasSupportedMagic(b []byte) bool {
	if len(b) < 12 {
		return false
	}
	if b[0] == 0xFF && b[1] == 0xD8 && b[2] == 0xFF {
		return true
	}
	if bytes.HasPrefix(b, []byte{0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}) {
		return true
	}
	if bytes.HasPrefix(b, []byte("RIFF")) && bytes.Equal(b[8:12], []byte("WEBP")) {
		return true
	}
	return false
}

// ProcessUpload validates magic bytes, checks decompression-bomb dimensions, decodes under concurrency bound,
// and re-encodes as JPEG (stripping all EXIF/GPS metadata).
func (p *Processor) ProcessUpload(ctx context.Context, raw []byte, includeThumb bool) (ProcessedImage, error) {
	if int64(len(raw)) > p.opts.MaxUploadBytes {
		return ProcessedImage{}, ErrTooLarge
	}
	if !HasSupportedMagic(raw) {
		return ProcessedImage{}, ErrInvalid
	}

	select {
	case p.sem <- struct{}{}:
		defer func() { <-p.sem }()
	case <-ctx.Done():
		return ProcessedImage{}, ctx.Err()
	}

	cfg, _, err := image.DecodeConfig(bytes.NewReader(raw))
	if err != nil || cfg.Width <= 0 || cfg.Height <= 0 {
		return ProcessedImage{}, ErrInvalid
	}
	if cfg.Width > p.opts.MaxEdgePx || cfg.Height > p.opts.MaxEdgePx {
		return ProcessedImage{}, ErrInvalid
	}
	if int64(cfg.Width)*int64(cfg.Height) > int64(p.opts.MaxPixels) {
		return ProcessedImage{}, ErrInvalid
	}

	src, _, err := image.Decode(bytes.NewReader(raw))
	if err != nil {
		return ProcessedImage{}, ErrInvalid
	}

	fullImg := resizeToMaxEdge(src, p.opts.FullMaxEdgePx)
	var fullBuf, thumbBuf bytes.Buffer
	if err := jpeg.Encode(&fullBuf, fullImg, &jpeg.Options{Quality: fullJPEGQuality}); err != nil {
		return ProcessedImage{}, err
	}
	if includeThumb {
		thumbImg := resizeToMaxEdge(fullImg, p.opts.ThumbMaxEdgePx)
		if err := jpeg.Encode(&thumbBuf, thumbImg, &jpeg.Options{Quality: thumbJPEGQuality}); err != nil {
			return ProcessedImage{}, err
		}
	}

	sum := sha256.Sum256(fullBuf.Bytes())
	return ProcessedImage{
		ID:         security.NewUUID(),
		SHA256:     hex.EncodeToString(sum[:]),
		MimeType:   "image/jpeg",
		Width:      fullImg.Bounds().Dx(),
		Height:     fullImg.Bounds().Dy(),
		FullBytes:  fullBuf.Bytes(),
		ThumbBytes: thumbBuf.Bytes(),
	}, nil
}

func resizeToMaxEdge(src image.Image, maxEdge int) image.Image {
	b := src.Bounds()
	w, h := b.Dx(), b.Dy()
	targetW, targetH := w, h
	largest := w
	if h > largest {
		largest = h
	}
	if largest > maxEdge {
		scale := float64(maxEdge) / float64(largest)
		targetW = int(float64(w)*scale + 0.5)
		targetH = int(float64(h)*scale + 0.5)
		if targetW < 1 {
			targetW = 1
		}
		if targetH < 1 {
			targetH = 1
		}
	}
	dst := image.NewRGBA(image.Rect(0, 0, targetW, targetH))
	draw.Draw(dst, dst.Bounds(), &image.Uniform{C: color.White}, image.Point{}, draw.Src)
	if targetW == w && targetH == h {
		draw.Draw(dst, dst.Bounds(), src, b.Min, draw.Over)
		return dst
	}
	draw.CatmullRom.Scale(dst, dst.Bounds(), src, b, draw.Over, nil)
	return dst
}

// SaveSingle stores one catalog cover photo atomically under a prefix directory.
func (p *Processor) SaveSingle(img ProcessedImage) (string, error) {
	if !p.CheckQuota(int64(len(img.FullBytes))) {
		return "", ErrQuotaFull
	}
	prefix := "xx"
	if len(img.SHA256) >= 2 {
		prefix = img.SHA256[:2]
	}
	absDir := filepath.Join(p.opts.RootDir, prefix)
	if err := os.MkdirAll(absDir, 0o700); err != nil {
		return "", err
	}
	rel := prefix + "/" + img.ID + ".jpg"
	if err := p.writeAtomic(rel, img.FullBytes); err != nil {
		return "", err
	}
	return rel, nil
}

// SaveBatch stores review full+thumb images atomically under YYYYMMDD subdirectory.
func (p *Processor) SaveBatch(images []ProcessedImage, now time.Time) ([]StoredImage, error) {
	if len(images) == 0 {
		return nil, nil
	}
	var totalBytes int64
	for _, img := range images {
		totalBytes += int64(len(img.FullBytes)) + int64(len(img.ThumbBytes))
	}
	if !p.CheckQuota(totalBytes) {
		return nil, ErrQuotaFull
	}
	dayDir := now.UTC().Format("20060102")
	if err := os.MkdirAll(filepath.Join(p.opts.RootDir, dayDir), 0o700); err != nil {
		return nil, err
	}

	stored := make([]StoredImage, 0, len(images))
	var created []string
	cleanup := func() { p.DeleteRelPaths(created) }
	for _, img := range images {
		fullRel := dayDir + "/" + img.ID + "-full.jpg"
		thumbRel := dayDir + "/" + img.ID + "-thumb.jpg"
		if err := p.writeAtomic(fullRel, img.FullBytes); err != nil {
			cleanup()
			return nil, err
		}
		created = append(created, fullRel)
		if err := p.writeAtomic(thumbRel, img.ThumbBytes); err != nil {
			cleanup()
			return nil, err
		}
		created = append(created, thumbRel)
		stored = append(stored, StoredImage{
			Processed:      img,
			StorageRelPath: fullRel,
			ThumbRelPath:   thumbRel,
		})
	}
	return stored, nil
}

func (p *Processor) writeAtomic(relPath string, data []byte) error {
	target, err := p.safeAbsPath(relPath)
	if err != nil {
		return err
	}
	tmp := target + ".tmp"
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o600)
	if err != nil {
		return err
	}
	if _, err := f.Write(data); err != nil {
		_ = f.Close()
		_ = os.Remove(tmp)
		return err
	}
	if err := f.Sync(); err != nil {
		_ = f.Close()
		_ = os.Remove(tmp)
		return err
	}
	if err := f.Close(); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	if err := os.Rename(tmp, target); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	p.usedBytes.Add(int64(len(data)))
	return nil
}

func (p *Processor) DeleteRelPaths(relPaths []string) {
	for _, rel := range relPaths {
		abs, err := p.safeAbsPath(rel)
		if err != nil {
			continue
		}
		info, err := os.Stat(abs)
		if err != nil {
			continue
		}
		size := info.Size()
		if err := os.Remove(abs); err == nil {
			p.usedBytes.Add(-size)
			parent := filepath.Dir(abs)
			if parent != filepath.Clean(p.opts.RootDir) {
				_ = os.Remove(parent)
			}
		}
	}
}

func (p *Processor) OpenSafe(relPath string) (*os.File, os.FileInfo, error) {
	abs, err := p.safeAbsPath(relPath)
	if err != nil {
		return nil, nil, err
	}
	f, err := os.Open(abs)
	if err != nil {
		return nil, nil, err
	}
	info, err := f.Stat()
	if err != nil || info.IsDir() {
		_ = f.Close()
		return nil, nil, os.ErrNotExist
	}
	return f, info, nil
}

func (p *Processor) SweepOrphans(referenced map[string]struct{}, minAge time.Duration, now time.Time) (int, error) {
	base := filepath.Clean(p.opts.RootDir)
	var toDelete []string
	var emptyDirs []string
	err := filepath.WalkDir(base, func(path string, d fs.DirEntry, err error) error {
		if err != nil {
			return nil
		}
		if d.IsDir() {
			if path != base {
				emptyDirs = append(emptyDirs, path)
			}
			return nil
		}
		rel, err := filepath.Rel(base, path)
		if err != nil {
			return nil
		}
		relSlash := filepath.ToSlash(rel)
		if _, ok := referenced[relSlash]; ok {
			return nil
		}
		info, err := d.Info()
		if err != nil {
			return nil
		}
		if now.Sub(info.ModTime()) >= minAge {
			toDelete = append(toDelete, relSlash)
		}
		return nil
	})
	if err != nil {
		return 0, err
	}
	p.DeleteRelPaths(toDelete)
	for _, dir := range emptyDirs {
		_ = os.Remove(dir)
	}
	_, _ = p.RecalculateDiskUsage()
	return len(toDelete), nil
}

func (p *Processor) safeAbsPath(relPath string) (string, error) {
	if relPath == "" || strings.Contains(relPath, "\x00") {
		return "", errors.New("invalid path")
	}
	cleaned := filepath.Clean(filepath.FromSlash(relPath))
	if filepath.IsAbs(cleaned) || cleaned == "." || strings.HasPrefix(cleaned, "..") {
		return "", errors.New("path traversal blocked")
	}
	base := filepath.Clean(p.opts.RootDir)
	full := filepath.Join(base, cleaned)
	relCheck, err := filepath.Rel(base, full)
	if err != nil || strings.HasPrefix(relCheck, "..") {
		return "", errors.New("path outside media dir")
	}
	return full, nil
}
