package store

import (
	"context"
	"crypto/subtle"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
)

var (
	ErrNotFound          = errors.New("post not found")
	ErrExpired           = errors.New("post expired")
	ErrInvalidToken      = errors.New("invalid manage token")
	ErrAlreadyReported   = errors.New("already reported")
	ErrQuotaExceeded     = errors.New("moderation quota exceeded")
)

type PostImageRecord struct {
	ID                 string `json:"id"`
	PostID             string `json:"-"`
	SortOrder          int    `json:"sortOrder"`
	SHA256             string `json:"-"`
	MimeType           string `json:"mimeType"`
	Width              int    `json:"width"`
	Height             int    `json:"height"`
	SizeBytes          int64  `json:"sizeBytes"`
	ThumbSizeBytes     int64  `json:"thumbSizeBytes"`
	StorageRelPath     string `json:"-"`
	ThumbRelPath       string `json:"-"`
	ModerationState    string `json:"-"`
	ModerationProvider string `json:"-"`
	CreatedAt          int64  `json:"-"`
}

type NewPostParams struct {
	ID               string
	Input            domain.NormalizedCreatePost
	Status           domain.PostStatus
	ModerationReason string
	ManageTokenHash  string
	IPHash           string
	SubnetHash       string
	CreatedAt        int64
	ExpiresAt        int64
	Images           []PostImageRecord
}

type ListPublicParams struct {
	Type     string
	Campus   string
	Category string
	Query    string
	Cursor   string
	Limit    int
	Now      int64
}

type PublicPostSummary struct {
	ID                string          `json:"id"`
	Type              domain.PostType `json:"type"`
	Campus            domain.Campus   `json:"campus"`
	Category          domain.Category `json:"category"`
	Title             string          `json:"title"`
	Description       string          `json:"description"`
	Location          string          `json:"location"`
	OccurredAt        string          `json:"occurredAt,omitempty"`
	HasContact        bool            `json:"hasContact"`
	HasPickupLocation bool            `json:"hasPickupLocation"`
	ThumbnailURL      string          `json:"thumbnailUrl,omitempty"`
	ImageCount        int             `json:"imageCount"`
	CreatedAt         int64           `json:"createdAt"`
	ExpiresAt         int64           `json:"expiresAt"`
}

type PublicImageView struct {
	ID       string `json:"id"`
	Width    int    `json:"width"`
	Height   int    `json:"height"`
	ThumbURL string `json:"thumbUrl"`
	FullURL  string `json:"fullUrl"`
}

type PublicPostDetail struct {
	ID             string            `json:"id"`
	Type           domain.PostType   `json:"type"`
	Campus         domain.Campus     `json:"campus"`
	Category       domain.Category   `json:"category"`
	Title          string            `json:"title"`
	Description    string            `json:"description"`
	Location       string            `json:"location"`
	Contact        string            `json:"contact,omitempty"`
	PickupLocation string            `json:"pickupLocation,omitempty"`
	OccurredAt     string            `json:"occurredAt,omitempty"`
	Images         []PublicImageView `json:"images"`
	CreatedAt      int64             `json:"createdAt"`
	ExpiresAt      int64             `json:"expiresAt"`
}

type MyPostStatusRequest struct {
	ID          string `json:"id"`
	ManageToken string `json:"manageToken"`
}

type MyPostStatusItem struct {
	ID          string            `json:"id"`
	Status      domain.PostStatus `json:"status"`
	ExpiresAt   int64             `json:"expiresAt,omitempty"`
	ReportCount int               `json:"reportCount,omitempty"`
}

type ImageMeta struct {
	ID             string
	PostID         string
	MimeType       string
	StorageRelPath string
	ThumbRelPath   string
	Status         domain.PostStatus
	ExpiresAt      int64
}

type feedCursor struct {
	CreatedAt int64  `json:"t"`
	ID        string `json:"i"`
}

func encodeCursor(createdAt int64, id string) string {
	raw, _ := json.Marshal(feedCursor{CreatedAt: createdAt, ID: id})
	return base64.RawURLEncoding.EncodeToString(raw)
}

func decodeCursor(token string) (feedCursor, bool) {
	if token == "" || len(token) > 256 {
		return feedCursor{}, false
	}
	raw, err := base64.RawURLEncoding.DecodeString(token)
	if err != nil {
		return feedCursor{}, false
	}
	var c feedCursor
	if err := json.Unmarshal(raw, &c); err != nil || c.CreatedAt <= 0 || !security.IsValidUUID(c.ID) {
		return feedCursor{}, false
	}
	return c, true
}

func escapeLike(raw string) string {
	r := strings.ReplaceAll(raw, `\`, `\\`)
	r = strings.ReplaceAll(r, `%`, `\%`)
	r = strings.ReplaceAll(r, `_`, `\_`)
	return "%" + r + "%"
}

// CreatePost inserts a post and its processed image metadata atomically.
func (s *Store) CreatePost(ctx context.Context, p NewPostParams) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO posts (
			id, type, campus, category, title, description, location,
			contact, pickup_location, occurred_at, status, moderation_reason,
			report_count, manage_token_hash, ip_hash, subnet_hash,
			created_at, updated_at, expires_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?)
	`,
		p.ID, string(p.Input.Type), string(p.Input.Campus), string(p.Input.Category),
		p.Input.Title, p.Input.Description, p.Input.Location,
		p.Input.Contact, p.Input.PickupLocation, p.Input.OccurredAt,
		string(p.Status), p.ModerationReason,
		p.ManageTokenHash, p.IPHash, p.SubnetHash,
		p.CreatedAt, p.CreatedAt, p.ExpiresAt,
	); err != nil {
		_ = tx.Rollback()
		return err
	}

	for _, img := range p.Images {
		if _, err := tx.ExecContext(ctx, `
			INSERT INTO post_images (
				id, post_id, sort_order, sha256, mime_type, width, height,
				size_bytes, thumb_size_bytes, storage_rel_path, thumb_rel_path,
				moderation_state, moderation_provider, created_at
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		`,
			img.ID, p.ID, img.SortOrder, img.SHA256, img.MimeType, img.Width, img.Height,
			img.SizeBytes, img.ThumbSizeBytes, img.StorageRelPath, img.ThumbRelPath,
			img.ModerationState, img.ModerationProvider, p.CreatedAt,
		); err != nil {
			_ = tx.Rollback()
			return err
		}
	}
	return tx.Commit()
}

// ListPublicPosts returns unexpired PUBLISHED summaries without exposing contact strings.
func (s *Store) ListPublicPosts(ctx context.Context, p ListPublicParams) ([]PublicPostSummary, string, error) {
	limit := p.Limit
	if limit <= 0 {
		limit = 20
	}
	if limit > 30 {
		limit = 30
	}

	conds := []string{"p.status = 'PUBLISHED'", "p.expires_at > ?"}
	args := []any{p.Now}

	if p.Type != "" {
		conds = append(conds, "p.type = ?")
		args = append(args, p.Type)
	}
	if p.Campus != "" {
		conds = append(conds, "p.campus = ?")
		args = append(args, p.Campus)
	}
	if p.Category != "" {
		conds = append(conds, "p.category = ?")
		args = append(args, p.Category)
	}
	if q := strings.TrimSpace(p.Query); q != "" {
		// Never match against contact so attackers cannot probe contact numbers via search.
		pat := escapeLike(q)
		conds = append(conds, "(p.title LIKE ? ESCAPE '\\' OR p.description LIKE ? ESCAPE '\\' OR p.location LIKE ? ESCAPE '\\' OR p.pickup_location LIKE ? ESCAPE '\\')")
		args = append(args, pat, pat, pat, pat)
	}
	if cur, ok := decodeCursor(p.Cursor); ok {
		conds = append(conds, "(p.created_at < ? OR (p.created_at = ? AND p.id < ?))")
		args = append(args, cur.CreatedAt, cur.CreatedAt, cur.ID)
	}

	query := fmt.Sprintf(`
		SELECT
			p.id, p.type, p.campus, p.category, p.title, p.description, p.location, p.occurred_at,
			(p.contact != '') AS has_contact,
			(p.pickup_location != '') AS has_pickup,
			COALESCE((SELECT id FROM post_images WHERE post_id = p.id ORDER BY sort_order ASC LIMIT 1), ''),
			(SELECT COUNT(*) FROM post_images WHERE post_id = p.id),
			p.created_at, p.expires_at
		FROM posts p
		WHERE %s
		ORDER BY p.created_at DESC, p.id DESC
		LIMIT ?
	`, strings.Join(conds, " AND "))
	args = append(args, limit+1)

	rows, err := s.readDB.QueryContext(ctx, query, args...)
	if err != nil {
		return nil, "", err
	}
	defer rows.Close()

	items := make([]PublicPostSummary, 0, limit)
	for rows.Next() {
		var it PublicPostSummary
		var t, c, cat, firstImgID string
		var hasContact, hasPickup int
		if err := rows.Scan(
			&it.ID, &t, &c, &cat, &it.Title, &it.Description, &it.Location, &it.OccurredAt,
			&hasContact, &hasPickup, &firstImgID, &it.ImageCount, &it.CreatedAt, &it.ExpiresAt,
		); err != nil {
			return nil, "", err
		}
		it.Type = domain.PostType(t)
		it.Campus = domain.Campus(c)
		it.Category = domain.Category(cat)
		it.HasContact = hasContact == 1
		it.HasPickupLocation = hasPickup == 1
		if firstImgID != "" {
			it.ThumbnailURL = fmt.Sprintf("/api/v1/images/%s?size=thumb", firstImgID)
		}
		items = append(items, it)
	}
	if err := rows.Err(); err != nil {
		return nil, "", err
	}

	nextCursor := ""
	if len(items) > limit {
		items = items[:limit]
		last := items[len(items)-1]
		nextCursor = encodeCursor(last.CreatedAt, last.ID)
	}
	return items, nextCursor, nil
}

// GetPublicPost returns full details for an unexpired PUBLISHED post.
func (s *Store) GetPublicPost(ctx context.Context, id string, now int64) (PublicPostDetail, error) {
	var d PublicPostDetail
	var t, c, cat, status string
	var expiresAt int64
	err := s.readDB.QueryRowContext(ctx, `
		SELECT id, type, campus, category, title, description, location, contact, pickup_location,
		       occurred_at, status, created_at, expires_at
		FROM posts WHERE id = ?
	`, id).Scan(
		&d.ID, &t, &c, &cat, &d.Title, &d.Description, &d.Location, &d.Contact, &d.PickupLocation,
		&d.OccurredAt, &status, &d.CreatedAt, &expiresAt,
	)
	if errors.Is(err, sql.ErrNoRows) {
		return PublicPostDetail{}, ErrNotFound
	}
	if err != nil {
		return PublicPostDetail{}, err
	}
	if expiresAt <= now {
		return PublicPostDetail{}, ErrExpired
	}
	if domain.PostStatus(status) != domain.StatusPublished {
		return PublicPostDetail{}, ErrNotFound
	}
	d.Type = domain.PostType(t)
	d.Campus = domain.Campus(c)
	d.Category = domain.Category(cat)
	d.ExpiresAt = expiresAt

	rows, err := s.readDB.QueryContext(ctx, `
		SELECT id, width, height FROM post_images WHERE post_id = ? ORDER BY sort_order ASC
	`, id)
	if err != nil {
		return PublicPostDetail{}, err
	}
	defer rows.Close()
	d.Images = make([]PublicImageView, 0)
	for rows.Next() {
		var imgID string
		var w, h int
		if err := rows.Scan(&imgID, &w, &h); err != nil {
			return PublicPostDetail{}, err
		}
		d.Images = append(d.Images, PublicImageView{
			ID:       imgID,
			Width:    w,
			Height:   h,
			ThumbURL: fmt.Sprintf("/api/v1/images/%s?size=thumb", imgID),
			FullURL:  fmt.Sprintf("/api/v1/images/%s?size=full", imgID),
		})
	}
	if err := rows.Err(); err != nil {
		return PublicPostDetail{}, err
	}
	return d, nil
}

// GetImageMeta returns storage paths and owner post status/expiry for public or admin serving.
func (s *Store) GetImageMeta(ctx context.Context, imageID string) (ImageMeta, error) {
	var m ImageMeta
	var status string
	err := s.readDB.QueryRowContext(ctx, `
		SELECT i.id, i.post_id, i.mime_type, i.storage_rel_path, i.thumb_rel_path, p.status, p.expires_at
		FROM post_images i
		JOIN posts p ON p.id = i.post_id
		WHERE i.id = ?
	`, imageID).Scan(&m.ID, &m.PostID, &m.MimeType, &m.StorageRelPath, &m.ThumbRelPath, &status, &m.ExpiresAt)
	if errors.Is(err, sql.ErrNoRows) {
		return ImageMeta{}, ErrNotFound
	}
	if err != nil {
		return ImageMeta{}, err
	}
	m.Status = domain.PostStatus(status)
	return m, nil
}

// ResolvePostByToken marks a post as RESOLVED if the token matches and the post is active.
func (s *Store) ResolvePostByToken(ctx context.Context, id, token string, now int64) (int64, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	var storedHash, status string
	var expiresAt int64
	err = tx.QueryRowContext(ctx,
		`SELECT manage_token_hash, status, expires_at FROM posts WHERE id = ?`, id,
	).Scan(&storedHash, &status, &expiresAt)
	if errors.Is(err, sql.ErrNoRows) {
		_ = tx.Rollback()
		return 0, ErrNotFound
	}
	if err != nil {
		_ = tx.Rollback()
		return 0, err
	}
	if !security.VerifyManageToken(token, storedHash) {
		_ = tx.Rollback()
		return 0, ErrInvalidToken
	}
	if expiresAt <= now {
		_ = tx.Rollback()
		return 0, ErrExpired
	}
	if domain.PostStatus(status) == domain.StatusRemoved || domain.PostStatus(status) == domain.StatusRejected {
		_ = tx.Rollback()
		return 0, ErrNotFound
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE posts SET status = 'RESOLVED', resolved_at = ?, updated_at = ? WHERE id = ?`,
		now, now, id,
	); err != nil {
		_ = tx.Rollback()
		return 0, err
	}
	if err := tx.Commit(); err != nil {
		return 0, err
	}
	return now, nil
}

// DeletePostByToken removes a post and returns all image relative paths for immediate disk deletion.
func (s *Store) DeletePostByToken(ctx context.Context, id, token string) ([]string, error) {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return nil, err
	}
	var storedHash string
	err = tx.QueryRowContext(ctx, `SELECT manage_token_hash FROM posts WHERE id = ?`, id).Scan(&storedHash)
	if errors.Is(err, sql.ErrNoRows) {
		_ = tx.Rollback()
		return nil, ErrNotFound
	}
	if err != nil {
		_ = tx.Rollback()
		return nil, err
	}
	if !security.VerifyManageToken(token, storedHash) {
		_ = tx.Rollback()
		return nil, ErrInvalidToken
	}
	paths, err := queryPostImagePathsTx(ctx, tx, id)
	if err != nil {
		_ = tx.Rollback()
		return nil, err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM posts WHERE id = ?`, id); err != nil {
		_ = tx.Rollback()
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	return paths, nil
}

// BatchMyPostStatus returns current states for client-held manage tokens without leaking token mismatch details.
func (s *Store) BatchMyPostStatus(ctx context.Context, reqs []MyPostStatusRequest, now int64) ([]MyPostStatusItem, error) {
	out := make([]MyPostStatusItem, 0, len(reqs))
	for _, r := range reqs {
		if !security.IsValidUUID(r.ID) || r.ManageToken == "" {
			out = append(out, MyPostStatusItem{ID: r.ID, Status: domain.StatusExpired})
			continue
		}
		var storedHash, status string
		var expiresAt int64
		var reportCount int
		err := s.readDB.QueryRowContext(ctx,
			`SELECT manage_token_hash, status, expires_at, report_count FROM posts WHERE id = ?`,
			r.ID,
		).Scan(&storedHash, &status, &expiresAt, &reportCount)
		if errors.Is(err, sql.ErrNoRows) {
			out = append(out, MyPostStatusItem{ID: r.ID, Status: domain.StatusExpired})
			continue
		}
		if err != nil {
			return nil, err
		}
		actual := security.HashManageToken(r.ManageToken)
		if subtle.ConstantTimeCompare([]byte(actual), []byte(storedHash)) != 1 {
			out = append(out, MyPostStatusItem{ID: r.ID, Status: domain.StatusExpired})
			continue
		}
		if expiresAt <= now {
			out = append(out, MyPostStatusItem{ID: r.ID, Status: domain.StatusExpired, ExpiresAt: expiresAt})
			continue
		}
		out = append(out, MyPostStatusItem{
			ID:          r.ID,
			Status:      domain.PostStatus(status),
			ExpiresAt:   expiresAt,
			ReportCount: reportCount,
		})
	}
	return out, nil
}

// CreateReport records a deduplicated report and folds the post once reportCount reaches threshold.
func (s *Store) CreateReport(ctx context.Context, postID, reporterIPHash string, reason domain.ReportReason, note string, foldThreshold int, now int64) (bool, error) {
	if foldThreshold < 1 {
		foldThreshold = 3
	}
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return false, err
	}
	var status string
	var expiresAt int64
	var reportCount int
	err = tx.QueryRowContext(ctx,
		`SELECT status, expires_at, report_count FROM posts WHERE id = ?`, postID,
	).Scan(&status, &expiresAt, &reportCount)
	if errors.Is(err, sql.ErrNoRows) {
		_ = tx.Rollback()
		return false, ErrNotFound
	}
	if err != nil {
		_ = tx.Rollback()
		return false, err
	}
	if expiresAt <= now {
		_ = tx.Rollback()
		return false, ErrExpired
	}
	if domain.PostStatus(status) != domain.StatusPublished && domain.PostStatus(status) != domain.StatusFoldedByReports {
		_ = tx.Rollback()
		return false, ErrNotFound
	}

	res, err := tx.ExecContext(ctx, `
		INSERT OR IGNORE INTO post_reports (post_id, reporter_ip_hash, reason_code, detail_note, created_at)
		VALUES (?, ?, ?, ?, ?)
	`, postID, reporterIPHash, string(reason), note, now)
	if err != nil {
		_ = tx.Rollback()
		return false, err
	}
	affected, _ := res.RowsAffected()
	if affected == 0 {
		_ = tx.Rollback()
		return false, ErrAlreadyReported
	}

	newCount := reportCount + 1
	folded := false
	newStatus := domain.PostStatus(status)
	if newStatus == domain.StatusPublished && newCount >= foldThreshold {
		newStatus = domain.StatusFoldedByReports
		folded = true
	}
	if _, err := tx.ExecContext(ctx, `
		UPDATE posts SET report_count = ?, status = ?, updated_at = ? WHERE id = ?
	`, newCount, string(newStatus), now, postID); err != nil {
		_ = tx.Rollback()
		return false, err
	}
	if err := tx.Commit(); err != nil {
		return false, err
	}
	return folded, nil
}

// CountRecentPostsLastHour counts newly created posts within the past 3600 seconds.
func (s *Store) CountRecentPostsLastHour(ctx context.Context, now int64) (int, error) {
	var n int
	err := s.readDB.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM posts WHERE created_at >= ?`, now-3600,
	).Scan(&n)
	return n, err
}

func queryPostImagePathsTx(ctx context.Context, tx *sql.Tx, postID string) ([]string, error) {
	rows, err := tx.QueryContext(ctx,
		`SELECT storage_rel_path, thumb_rel_path FROM post_images WHERE post_id = ?`, postID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var paths []string
	for rows.Next() {
		var full, thumb string
		if err := rows.Scan(&full, &thumb); err != nil {
			return nil, err
		}
		if full != "" {
			paths = append(paths, full)
		}
		if thumb != "" {
			paths = append(paths, thumb)
		}
	}
	return paths, rows.Err()
}

// Ensure time import is used when compiling with future helpers.
var _ = time.Unix
