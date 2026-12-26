package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"strconv"
	"strings"
)

var (
	ErrStallNotFound = errors.New("stall not found")
	ErrPhotoNotFound = errors.New("catalog photo not found")
)

type CampusRecord struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	SortOrder int    `json:"sortOrder"`
	Enabled   bool   `json:"enabled"`
}

type CanteenRecord struct {
	ID        string `json:"id"`
	CampusID  string `json:"campusId"`
	Name      string `json:"name"`
	Subtitle  string `json:"subtitle"`
	SortOrder int    `json:"sortOrder"`
	Enabled   bool   `json:"enabled"`
}

type FloorRecord struct {
	ID        string          `json:"id"`
	CanteenID string          `json:"canteenId"`
	Code      string          `json:"code"`
	Title     string          `json:"title"`
	Subtitle  string          `json:"subtitle"`
	TopType   string          `json:"topType"`
	Layout    json.RawMessage `json:"layout"`
	SortOrder int             `json:"sortOrder"`
	Enabled   bool            `json:"enabled"`
}

type DishRecord struct {
	ID        int64  `json:"id"`
	StallID   string `json:"stallId,omitempty"`
	Name      string `json:"name"`
	PriceText string `json:"priceText"`
	Note      string `json:"note"`
	SortOrder int    `json:"sortOrder"`
}

type CatalogPhotoRecord struct {
	ID             string `json:"id"`
	SHA256         string `json:"sha256"`
	Width          int    `json:"width"`
	Height         int    `json:"height"`
	SizeBytes      int64  `json:"sizeBytes"`
	StorageRelPath string `json:"-"`
	CreatedAt      int64  `json:"createdAt"`
}

type StallRecord struct {
	ID            string       `json:"id"`
	FloorID       string       `json:"floorId"`
	SectionID     string       `json:"sectionId"`
	GroupIndex    int          `json:"groupIndex"`
	IsTop         bool         `json:"isTop"`
	Code          string       `json:"code"`
	ShortName     string       `json:"shortName"`
	FullName      string       `json:"fullName"`
	Zone          string       `json:"zone"`
	Category      string       `json:"category"`
	Status        string       `json:"status"`
	SpanHint      string       `json:"spanHint"`
	RefPrice      int          `json:"refPrice"`
	Subtitle      string       `json:"subtitle"`
	Summary       string       `json:"summary"`
	CoverPhotoID  string       `json:"coverPhotoId,omitempty"`
	CoverPhotoURL string       `json:"coverPhotoUrl,omitempty"`
	SortOrder     int          `json:"sortOrder"`
	AvgScore      *float64     `json:"avgScore"`
	AvgTaste      *float64     `json:"avgTaste"`
	AvgValue      *float64     `json:"avgValue"`
	AvgSpeed      *float64     `json:"avgSpeed"`
	ReviewCount   int          `json:"reviewCount"`
	UpdatedAt     int64        `json:"updatedAt"`
	Dishes        []DishRecord `json:"dishes"`
}

type StallSummary struct {
	ID          string   `json:"id"`
	AvgScore    *float64 `json:"avgScore"`
	AvgTaste    *float64 `json:"avgTaste"`
	AvgValue    *float64 `json:"avgValue"`
	AvgSpeed    *float64 `json:"avgSpeed"`
	ReviewCount int      `json:"reviewCount"`
	UpdatedAt   int64    `json:"updatedAt"`
}

type StallDetail struct {
	StallRecord
	ScoreDistribution map[int]int `json:"scoreDistribution"`
}

type CatalogSnapshot struct {
	Version  string          `json:"version"`
	Campuses []CampusRecord  `json:"campuses"`
	Canteens []CanteenRecord `json:"canteens"`
	Floors   []FloorRecord   `json:"floors"`
	Stalls   []StallRecord   `json:"stalls"`
}

// SeedBundle mirrors the JSON output from scripts/import_zhushan_seed.py.
type SeedBundle struct {
	SchemaVersion int             `json:"schemaVersion"`
	Campuses      []CampusRecord  `json:"campuses"`
	Canteens      []CanteenRecord `json:"canteens"`
	Floors        []FloorRecord   `json:"floors"`
	Stalls        []SeedStall     `json:"stalls"`
}

type SeedStall struct {
	ID             string       `json:"id"`
	FloorID        string       `json:"floorId"`
	SectionID      string       `json:"sectionId"`
	GroupIndex     int          `json:"groupIndex"`
	IsTop          bool         `json:"isTop"`
	Code           string       `json:"code"`
	ShortName      string       `json:"shortName"`
	FullName       string       `json:"fullName"`
	Zone           string       `json:"zone"`
	Category       string       `json:"category"`
	Status         string       `json:"status"`
	SpanHint       string       `json:"spanHint"`
	RefPrice       int          `json:"refPrice"`
	Subtitle       string       `json:"subtitle"`
	Summary        string       `json:"summary"`
	CoverPhotoFile string       `json:"coverPhotoFile"`
	SortOrder      int          `json:"sortOrder"`
	Dishes         []DishRecord `json:"dishes"`
}

func boolToInt(b bool) int {
	if b {
		return 1
	}
	return 0
}

func bumpCatalogVersionTx(ctx context.Context, tx *sql.Tx, now int64) error {
	var raw string
	err := tx.QueryRowContext(ctx, `SELECT value FROM system_settings WHERE key = 'catalog_version'`).Scan(&raw)
	ver := 1
	if err == nil {
		if parsed, convErr := strconv.Atoi(raw); convErr == nil && parsed >= 1 {
			ver = parsed + 1
		}
	}
	_, err = tx.ExecContext(ctx,
		`INSERT INTO system_settings (key, value, updated_at) VALUES ('catalog_version', ?, ?)
		 ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`,
		strconv.Itoa(ver), now,
	)
	return err
}

// ImportCatalogSeed upserts catalog metadata idempotently while never overwriting real review aggregates.
func (s *Store) ImportCatalogSeed(ctx context.Context, seed SeedBundle, photoByStall map[string]CatalogPhotoRecord, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()

	for _, c := range seed.Campuses {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO campuses (id, name, sort_order, enabled) VALUES (?, ?, ?, ?)
			 ON CONFLICT(id) DO UPDATE SET name = excluded.name, sort_order = excluded.sort_order, enabled = excluded.enabled`,
			c.ID, c.Name, c.SortOrder, boolToInt(c.Enabled),
		); err != nil {
			return fmt.Errorf("upsert campus %s: %w", c.ID, err)
		}
	}

	for _, cn := range seed.Canteens {
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO canteens (id, campus_id, name, subtitle, sort_order, enabled) VALUES (?, ?, ?, ?, ?, ?)
			 ON CONFLICT(id) DO UPDATE SET campus_id = excluded.campus_id, name = excluded.name, subtitle = excluded.subtitle, sort_order = excluded.sort_order, enabled = excluded.enabled`,
			cn.ID, cn.CampusID, cn.Name, cn.Subtitle, cn.SortOrder, boolToInt(cn.Enabled),
		); err != nil {
			return fmt.Errorf("upsert canteen %s: %w", cn.ID, err)
		}
	}

	for _, fl := range seed.Floors {
		layout := strings.TrimSpace(string(fl.Layout))
		if layout == "" {
			layout = "{}"
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO floors (id, canteen_id, code, title, subtitle, top_type, layout_json, sort_order, enabled)
			 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
			 ON CONFLICT(id) DO UPDATE SET
			     canteen_id = excluded.canteen_id,
			     code = excluded.code,
			     title = excluded.title,
			     subtitle = excluded.subtitle,
			     top_type = excluded.top_type,
			     layout_json = excluded.layout_json,
			     sort_order = excluded.sort_order,
			     enabled = excluded.enabled`,
			fl.ID, fl.CanteenID, fl.Code, fl.Title, fl.Subtitle, fl.TopType, layout, fl.SortOrder, boolToInt(fl.Enabled),
		); err != nil {
			return fmt.Errorf("upsert floor %s: %w", fl.ID, err)
		}
	}

	for _, st := range seed.Stalls {
		var coverID sql.NullString
		if p, ok := photoByStall[st.ID]; ok {
			if _, err := tx.ExecContext(ctx,
				`INSERT INTO catalog_photos (id, sha256, width, height, size_bytes, storage_rel_path, created_at)
				 VALUES (?, ?, ?, ?, ?, ?, ?)
				 ON CONFLICT(id) DO NOTHING`,
				p.ID, p.SHA256, p.Width, p.Height, p.SizeBytes, p.StorageRelPath, now,
			); err != nil {
				return fmt.Errorf("insert catalog photo for %s: %w", st.ID, err)
			}
			coverID = sql.NullString{String: p.ID, Valid: true}
		}

		if _, err := tx.ExecContext(ctx,
			`INSERT INTO stalls (
				id, floor_id, section_id, group_index, is_top, code, short_name, full_name, zone,
				category, status, span_hint, ref_price, subtitle, summary, cover_photo_id,
				sort_order, avg_score, avg_taste, avg_value, avg_speed, review_count, updated_at
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, 0, ?)
			ON CONFLICT(id) DO UPDATE SET
				floor_id = excluded.floor_id,
				section_id = excluded.section_id,
				group_index = excluded.group_index,
				is_top = excluded.is_top,
				code = excluded.code,
				short_name = excluded.short_name,
				full_name = excluded.full_name,
				zone = excluded.zone,
				category = excluded.category,
				status = excluded.status,
				span_hint = excluded.span_hint,
				ref_price = excluded.ref_price,
				subtitle = excluded.subtitle,
				summary = excluded.summary,
				cover_photo_id = COALESCE(excluded.cover_photo_id, stalls.cover_photo_id),
				sort_order = excluded.sort_order,
				updated_at = excluded.updated_at`,
			st.ID, st.FloorID, st.SectionID, st.GroupIndex, boolToInt(st.IsTop),
			st.Code, st.ShortName, st.FullName, st.Zone,
			st.Category, st.Status, st.SpanHint, st.RefPrice, st.Subtitle, st.Summary,
			coverID, st.SortOrder, now,
		); err != nil {
			return fmt.Errorf("upsert stall %s: %w", st.ID, err)
		}

		if _, err := tx.ExecContext(ctx, `DELETE FROM stall_dishes WHERE stall_id = ?`, st.ID); err != nil {
			return fmt.Errorf("reset dishes %s: %w", st.ID, err)
		}
		for idx, d := range st.Dishes {
			ord := d.SortOrder
			if ord <= 0 {
				ord = idx + 1
			}
			if _, err := tx.ExecContext(ctx,
				`INSERT INTO stall_dishes (stall_id, name, price_text, note, sort_order) VALUES (?, ?, ?, ?, ?)`,
				st.ID, d.Name, d.PriceText, d.Note, ord,
			); err != nil {
				return fmt.Errorf("insert dish for %s: %w", st.ID, err)
			}
		}
	}

	if err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}

// GetCatalogVersion builds a compact version token combining catalog_version and stalls MAX(updated_at).
func (s *Store) GetCatalogVersion(ctx context.Context) (string, error) {
	var ver string
	err := s.readDB.QueryRowContext(ctx, `SELECT value FROM system_settings WHERE key = 'catalog_version'`).Scan(&ver)
	if errors.Is(err, sql.ErrNoRows) {
		ver = "1"
	} else if err != nil {
		return "", err
	}
	var maxUpd int64
	if err := s.readDB.QueryRowContext(ctx, `SELECT COALESCE(MAX(updated_at), 0) FROM stalls`).Scan(&maxUpd); err != nil {
		return "", err
	}
	return fmt.Sprintf("v%s-%d", ver, maxUpd), nil
}

// GetCatalog returns campuses, canteens, floors, and stalls with nested dishes.
func (s *Store) GetCatalog(ctx context.Context, campusID, canteenID string, includeDisabled bool) (CatalogSnapshot, error) {
	ver, err := s.GetCatalogVersion(ctx)
	if err != nil {
		return CatalogSnapshot{}, err
	}
	snap := CatalogSnapshot{
		Version:  ver,
		Campuses: []CampusRecord{},
		Canteens: []CanteenRecord{},
		Floors:   []FloorRecord{},
		Stalls:   []StallRecord{},
	}

	// Campuses
	cQuery := `SELECT id, name, sort_order, enabled FROM campuses`
	var cArgs []any
	var cWhere []string
	if !includeDisabled {
		cWhere = append(cWhere, "enabled = 1")
	}
	if campusID != "" {
		cWhere = append(cWhere, "id = ?")
		cArgs = append(cArgs, campusID)
	}
	if len(cWhere) > 0 {
		cQuery += " WHERE " + strings.Join(cWhere, " AND ")
	}
	cQuery += " ORDER BY sort_order ASC, id ASC"
	cRows, err := s.readDB.QueryContext(ctx, cQuery, cArgs...)
	if err != nil {
		return CatalogSnapshot{}, err
	}
	campusSet := make(map[string]struct{})
	for cRows.Next() {
		var r CampusRecord
		var en int
		if err := cRows.Scan(&r.ID, &r.Name, &r.SortOrder, &en); err != nil {
			_ = cRows.Close()
			return CatalogSnapshot{}, err
		}
		r.Enabled = en != 0
		snap.Campuses = append(snap.Campuses, r)
		campusSet[r.ID] = struct{}{}
	}
	_ = cRows.Close()
	if err := cRows.Err(); err != nil {
		return CatalogSnapshot{}, err
	}

	// Canteens
	cnQuery := `SELECT id, campus_id, name, subtitle, sort_order, enabled FROM canteens`
	var cnArgs []any
	var cnWhere []string
	if !includeDisabled {
		cnWhere = append(cnWhere, "enabled = 1")
	}
	if campusID != "" {
		cnWhere = append(cnWhere, "campus_id = ?")
		cnArgs = append(cnArgs, campusID)
	}
	if canteenID != "" {
		cnWhere = append(cnWhere, "id = ?")
		cnArgs = append(cnArgs, canteenID)
	}
	if len(cnWhere) > 0 {
		cnQuery += " WHERE " + strings.Join(cnWhere, " AND ")
	}
	cnQuery += " ORDER BY sort_order ASC, id ASC"
	cnRows, err := s.readDB.QueryContext(ctx, cnQuery, cnArgs...)
	if err != nil {
		return CatalogSnapshot{}, err
	}
	canteenIDs := make([]string, 0)
	for cnRows.Next() {
		var r CanteenRecord
		var en int
		if err := cnRows.Scan(&r.ID, &r.CampusID, &r.Name, &r.Subtitle, &r.SortOrder, &en); err != nil {
			_ = cnRows.Close()
			return CatalogSnapshot{}, err
		}
		if _, ok := campusSet[r.CampusID]; !ok && !includeDisabled {
			continue
		}
		r.Enabled = en != 0
		snap.Canteens = append(snap.Canteens, r)
		canteenIDs = append(canteenIDs, r.ID)
	}
	_ = cnRows.Close()
	if err := cnRows.Err(); err != nil {
		return CatalogSnapshot{}, err
	}
	if len(canteenIDs) == 0 {
		return snap, nil
	}

	// Floors
	placeholders := strings.TrimRight(strings.Repeat("?,", len(canteenIDs)), ",")
	fArgs := make([]any, 0, len(canteenIDs))
	for _, id := range canteenIDs {
		fArgs = append(fArgs, id)
	}
	fQuery := `SELECT id, canteen_id, code, title, subtitle, top_type, layout_json, sort_order, enabled
		FROM floors WHERE canteen_id IN (` + placeholders + `)`
	if !includeDisabled {
		fQuery += " AND enabled = 1"
	}
	fQuery += " ORDER BY sort_order ASC, id ASC"
	fRows, err := s.readDB.QueryContext(ctx, fQuery, fArgs...)
	if err != nil {
		return CatalogSnapshot{}, err
	}
	floorIDs := make([]string, 0)
	for fRows.Next() {
		var r FloorRecord
		var layoutStr string
		var en int
		if err := fRows.Scan(&r.ID, &r.CanteenID, &r.Code, &r.Title, &r.Subtitle, &r.TopType, &layoutStr, &r.SortOrder, &en); err != nil {
			_ = fRows.Close()
			return CatalogSnapshot{}, err
		}
		r.Layout = json.RawMessage(layoutStr)
		r.Enabled = en != 0
		snap.Floors = append(snap.Floors, r)
		floorIDs = append(floorIDs, r.ID)
	}
	_ = fRows.Close()
	if err := fRows.Err(); err != nil {
		return CatalogSnapshot{}, err
	}
	if len(floorIDs) == 0 {
		return snap, nil
	}

	// Stalls
	flPlaceholders := strings.TrimRight(strings.Repeat("?,", len(floorIDs)), ",")
	stArgs := make([]any, 0, len(floorIDs))
	for _, id := range floorIDs {
		stArgs = append(stArgs, id)
	}
	stRows, err := s.readDB.QueryContext(ctx,
		`SELECT id, floor_id, section_id, group_index, is_top, code, short_name, full_name, zone,
		        category, status, span_hint, ref_price, subtitle, summary, cover_photo_id,
		        sort_order, avg_score, avg_taste, avg_value, avg_speed, review_count, updated_at
		 FROM stalls
		 WHERE floor_id IN (`+flPlaceholders+`)
		 ORDER BY floor_id ASC, is_top DESC, sort_order ASC, id ASC`,
		stArgs...,
	)
	if err != nil {
		return CatalogSnapshot{}, err
	}
	stallIdx := make(map[string]int)
	for stRows.Next() {
		r, err := scanStallRow(stRows)
		if err != nil {
			_ = stRows.Close()
			return CatalogSnapshot{}, err
		}
		r.Dishes = []DishRecord{}
		stallIdx[r.ID] = len(snap.Stalls)
		snap.Stalls = append(snap.Stalls, r)
	}
	_ = stRows.Close()
	if err := stRows.Err(); err != nil {
		return CatalogSnapshot{}, err
	}

	// Dishes
	if len(snap.Stalls) > 0 {
		dRows, err := s.readDB.QueryContext(ctx,
			`SELECT id, stall_id, name, price_text, note, sort_order
			 FROM stall_dishes
			 ORDER BY stall_id ASC, sort_order ASC, id ASC`,
		)
		if err != nil {
			return CatalogSnapshot{}, err
		}
		for dRows.Next() {
			var d DishRecord
			if err := dRows.Scan(&d.ID, &d.StallID, &d.Name, &d.PriceText, &d.Note, &d.SortOrder); err != nil {
				_ = dRows.Close()
				return CatalogSnapshot{}, err
			}
			if idx, ok := stallIdx[d.StallID]; ok {
				snap.Stalls[idx].Dishes = append(snap.Stalls[idx].Dishes, d)
			}
		}
		_ = dRows.Close()
		if err := dRows.Err(); err != nil {
			return CatalogSnapshot{}, err
		}
	}

	return snap, nil
}

type scanner interface {
	Scan(dest ...any) error
}

func scanStallRow(sc scanner) (StallRecord, error) {
	var r StallRecord
	var isTop int
	var coverID sql.NullString
	var avgScore, avgTaste, avgValue, avgSpeed sql.NullFloat64
	err := sc.Scan(
		&r.ID, &r.FloorID, &r.SectionID, &r.GroupIndex, &isTop,
		&r.Code, &r.ShortName, &r.FullName, &r.Zone,
		&r.Category, &r.Status, &r.SpanHint, &r.RefPrice, &r.Subtitle, &r.Summary,
		&coverID, &r.SortOrder, &avgScore, &avgTaste, &avgValue, &avgSpeed,
		&r.ReviewCount, &r.UpdatedAt,
	)
	if err != nil {
		return r, err
	}
	r.IsTop = isTop != 0
	if coverID.Valid && coverID.String != "" {
		r.CoverPhotoID = coverID.String
		r.CoverPhotoURL = "/api/v1/catalog/photos/" + coverID.String
	}
	if avgScore.Valid {
		v := avgScore.Float64
		r.AvgScore = &v
	}
	if avgTaste.Valid {
		v := avgTaste.Float64
		r.AvgTaste = &v
	}
	if avgValue.Valid {
		v := avgValue.Float64
		r.AvgValue = &v
	}
	if avgSpeed.Valid {
		v := avgSpeed.Float64
		r.AvgSpeed = &v
	}
	return r, nil
}

func (s *Store) GetStallDetail(ctx context.Context, stallID string) (StallDetail, error) {
	row := s.readDB.QueryRowContext(ctx,
		`SELECT id, floor_id, section_id, group_index, is_top, code, short_name, full_name, zone,
		        category, status, span_hint, ref_price, subtitle, summary, cover_photo_id,
		        sort_order, avg_score, avg_taste, avg_value, avg_speed, review_count, updated_at
		 FROM stalls WHERE id = ?`,
		stallID,
	)
	st, err := scanStallRow(row)
	if errors.Is(err, sql.ErrNoRows) {
		return StallDetail{}, ErrStallNotFound
	}
	if err != nil {
		return StallDetail{}, err
	}
	st.Dishes = []DishRecord{}
	dRows, err := s.readDB.QueryContext(ctx,
		`SELECT id, stall_id, name, price_text, note, sort_order
		 FROM stall_dishes WHERE stall_id = ? ORDER BY sort_order ASC, id ASC`,
		stallID,
	)
	if err != nil {
		return StallDetail{}, err
	}
	for dRows.Next() {
		var d DishRecord
		if err := dRows.Scan(&d.ID, &d.StallID, &d.Name, &d.PriceText, &d.Note, &d.SortOrder); err != nil {
			_ = dRows.Close()
			return StallDetail{}, err
		}
		st.Dishes = append(st.Dishes, d)
	}
	_ = dRows.Close()
	if err := dRows.Err(); err != nil {
		return StallDetail{}, err
	}

	dist := map[int]int{1: 0, 2: 0, 3: 0, 4: 0, 5: 0}
	rRows, err := s.readDB.QueryContext(ctx,
		`SELECT CAST(ROUND(overall_score) AS INTEGER) AS bucket, COUNT(*)
		 FROM reviews
		 WHERE stall_id = ? AND status = 'PUBLISHED'
		 GROUP BY bucket`,
		stallID,
	)
	if err != nil {
		return StallDetail{}, err
	}
	for rRows.Next() {
		var b, cnt int
		if err := rRows.Scan(&b, &cnt); err != nil {
			_ = rRows.Close()
			return StallDetail{}, err
		}
		if b >= 1 && b <= 5 {
			dist[b] = cnt
		}
	}
	_ = rRows.Close()
	return StallDetail{StallRecord: st, ScoreDistribution: dist}, nil
}

func (s *Store) StallExists(ctx context.Context, stallID string) (bool, error) {
	var ok int
	err := s.readDB.QueryRowContext(ctx, `SELECT 1 FROM stalls WHERE id = ?`, stallID).Scan(&ok)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return err == nil, err
}

func (s *Store) GetCatalogPhoto(ctx context.Context, id string) (CatalogPhotoRecord, error) {
	var p CatalogPhotoRecord
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id, sha256, width, height, size_bytes, storage_rel_path, created_at
		 FROM catalog_photos WHERE id = ?`, id,
	).Scan(&p.ID, &p.SHA256, &p.Width, &p.Height, &p.SizeBytes, &p.StorageRelPath, &p.CreatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return CatalogPhotoRecord{}, ErrPhotoNotFound
	}
	return p, err
}

func (s *Store) FindCatalogPhotoBySHA256(ctx context.Context, sha256 string) (CatalogPhotoRecord, bool, error) {
	var p CatalogPhotoRecord
	err := s.readDB.QueryRowContext(ctx,
		`SELECT id, sha256, width, height, size_bytes, storage_rel_path, created_at
		 FROM catalog_photos WHERE sha256 = ? LIMIT 1`, sha256,
	).Scan(&p.ID, &p.SHA256, &p.Width, &p.Height, &p.SizeBytes, &p.StorageRelPath, &p.CreatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return CatalogPhotoRecord{}, false, nil
	}
	if err != nil {
		return CatalogPhotoRecord{}, false, err
	}
	return p, true, nil
}

func (s *Store) InsertCatalogPhoto(ctx context.Context, p CatalogPhotoRecord) error {
	_, err := s.writeDB.ExecContext(ctx,
		`INSERT INTO catalog_photos (id, sha256, width, height, size_bytes, storage_rel_path, created_at)
		 VALUES (?, ?, ?, ?, ?, ?, ?)`,
		p.ID, p.SHA256, p.Width, p.Height, p.SizeBytes, p.StorageRelPath, p.CreatedAt,
	)
	return err
}

func (s *Store) UpsertCanteen(ctx context.Context, c CanteenRecord, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO canteens (id, campus_id, name, subtitle, sort_order, enabled) VALUES (?, ?, ?, ?, ?, ?)
		 ON CONFLICT(id) DO UPDATE SET campus_id = excluded.campus_id, name = excluded.name, subtitle = excluded.subtitle, sort_order = excluded.sort_order, enabled = excluded.enabled`,
		c.ID, c.CampusID, c.Name, c.Subtitle, c.SortOrder, boolToInt(c.Enabled),
	); err != nil {
		return err
	}
	if err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) UpsertFloor(ctx context.Context, f FloorRecord, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	layout := strings.TrimSpace(string(f.Layout))
	if layout == "" {
		layout = "{}"
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO floors (id, canteen_id, code, title, subtitle, top_type, layout_json, sort_order, enabled)
		 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
		 ON CONFLICT(id) DO UPDATE SET canteen_id = excluded.canteen_id, code = excluded.code, title = excluded.title,
		     subtitle = excluded.subtitle, top_type = excluded.top_type, layout_json = excluded.layout_json,
		     sort_order = excluded.sort_order, enabled = excluded.enabled`,
		f.ID, f.CanteenID, f.Code, f.Title, f.Subtitle, f.TopType, layout, f.SortOrder, boolToInt(f.Enabled),
	); err != nil {
		return err
	}
	if err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) UpsertStall(ctx context.Context, st StallRecord, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	var coverID sql.NullString
	if st.CoverPhotoID != "" {
		coverID = sql.NullString{String: st.CoverPhotoID, Valid: true}
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO stalls (
			id, floor_id, section_id, group_index, is_top, code, short_name, full_name, zone,
			category, status, span_hint, ref_price, subtitle, summary, cover_photo_id,
			sort_order, avg_score, avg_taste, avg_value, avg_speed, review_count, updated_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL, 0, ?)
		ON CONFLICT(id) DO UPDATE SET
			floor_id = excluded.floor_id,
			section_id = excluded.section_id,
			group_index = excluded.group_index,
			is_top = excluded.is_top,
			code = excluded.code,
			short_name = excluded.short_name,
			full_name = excluded.full_name,
			zone = excluded.zone,
			category = excluded.category,
			status = excluded.status,
			span_hint = excluded.span_hint,
			ref_price = excluded.ref_price,
			subtitle = excluded.subtitle,
			summary = excluded.summary,
			cover_photo_id = CASE WHEN excluded.cover_photo_id IS NOT NULL THEN excluded.cover_photo_id ELSE stalls.cover_photo_id END,
			sort_order = excluded.sort_order,
			updated_at = excluded.updated_at`,
		st.ID, st.FloorID, st.SectionID, st.GroupIndex, boolToInt(st.IsTop),
		st.Code, st.ShortName, st.FullName, st.Zone,
		st.Category, st.Status, st.SpanHint, st.RefPrice, st.Subtitle, st.Summary,
		coverID, st.SortOrder, now,
	); err != nil {
		return err
	}
	if err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) ReplaceStallDishes(ctx context.Context, stallID string, dishes []DishRecord, now int64) error {
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback() }()
	var ok int
	if err := tx.QueryRowContext(ctx, `SELECT 1 FROM stalls WHERE id = ?`, stallID).Scan(&ok); errors.Is(err, sql.ErrNoRows) {
		return ErrStallNotFound
	} else if err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM stall_dishes WHERE stall_id = ?`, stallID); err != nil {
		return err
	}
	for idx, d := range dishes {
		ord := d.SortOrder
		if ord <= 0 {
			ord = idx + 1
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO stall_dishes (stall_id, name, price_text, note, sort_order) VALUES (?, ?, ?, ?, ?)`,
			stallID, d.Name, d.PriceText, d.Note, ord,
		); err != nil {
			return err
		}
	}
	if _, err := tx.ExecContext(ctx, `UPDATE stalls SET updated_at = ? WHERE id = ?`, now, stallID); err != nil {
		return err
	}
	if err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return err
	}
	return tx.Commit()
}
