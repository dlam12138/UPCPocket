package store

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/dlam12138/UPCPocket/services/course-eval/internal/domain"
)

type SeedCollege struct {
	ID      string   `json:"id"`
	Code    string   `json:"code"`
	Name    string   `json:"name"`
	Aliases []string `json:"aliases"`
	Campus  *string  `json:"campus"`
}

type SeedTerm struct {
	ID        string `json:"id"`
	Code      string `json:"code"`
	YearTerm  string `json:"year_term"`
	IsCurrent bool   `json:"is_current"`
}

type SeedTeacher struct {
	ID       string   `json:"id"`
	SourceID *string  `json:"source_id"`
	Name     string   `json:"name"`
	Title    *string  `json:"title"`
	CollegeID string  `json:"college_id"`
	Campus   *string  `json:"campus"`
	Tags     []string `json:"tags"`
}

type SeedCourse struct {
	ID        string  `json:"id"`
	Code      *string `json:"code"`
	Name      string  `json:"name"`
	CollegeID *string `json:"college_id"`
}

type SeedOffering struct {
	ID        string  `json:"id"`
	TeacherID string  `json:"teacher_id"`
	CourseID  string  `json:"course_id"`
	TermID    string  `json:"term_id"`
	SourceID  *string `json:"source_id"`
}

type SeedImportBatch struct {
	Dataset    string          `json:"dataset"`
	Checksum   string          `json:"checksum"`
	ImportedAt string          `json:"imported_at"`
	Counts     json.RawMessage `json:"counts"`
}

type SeedBundle struct {
	Colleges  []SeedCollege
	Terms     []SeedTerm
	Teachers  []SeedTeacher
	Courses   []SeedCourse
	Offerings []SeedOffering
	Batches   []SeedImportBatch
}

type ImportBatchView struct {
	ID          string          `json:"id"`
	Dataset     string          `json:"dataset"`
	Source      string          `json:"source"`
	Checksum    string          `json:"checksum"`
	SummaryJSON json.RawMessage `json:"summary"`
	ImportedAt  int64           `json:"importedAt"`
}

type ImportSummary struct {
	Colleges        int `json:"colleges"`
	Terms           int `json:"terms"`
	Teachers        int `json:"teachers"`
	Courses         int `json:"courses"`
	Offerings       int `json:"offerings"`
	PinnedSkipped   int `json:"pinnedSkipped"`
	RemovedSkipped  int `json:"removedSkipped"`
	BatchesRecorded int `json:"batchesRecorded"`
}

func readJSONFile(path string, dst any) error {
	raw, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	return json.Unmarshal(raw, dst)
}

func LoadSeedDir(dir string) (SeedBundle, error) {
	var b SeedBundle
	if err := readJSONFile(filepath.Join(dir, "colleges.json"), &b.Colleges); err != nil {
		return b, fmt.Errorf("read colleges.json: %w", err)
	}
	if err := readJSONFile(filepath.Join(dir, "terms.json"), &b.Terms); err != nil {
		return b, fmt.Errorf("read terms.json: %w", err)
	}
	if err := readJSONFile(filepath.Join(dir, "teachers.json"), &b.Teachers); err != nil {
		return b, fmt.Errorf("read teachers.json: %w", err)
	}
	if err := readJSONFile(filepath.Join(dir, "courses.json"), &b.Courses); err != nil {
		return b, fmt.Errorf("read courses.json: %w", err)
	}
	if err := readJSONFile(filepath.Join(dir, "course-offerings.json"), &b.Offerings); err != nil {
		return b, fmt.Errorf("read course-offerings.json: %w", err)
	}
	batchPath := filepath.Join(dir, "import-batches.json")
	if _, err := os.Stat(batchPath); err == nil {
		if err := readJSONFile(batchPath, &b.Batches); err != nil {
			return b, fmt.Errorf("read import-batches.json: %w", err)
		}
	}
	manifestPath := filepath.Join(dir, "manifest.json")
	if _, err := os.Stat(manifestPath); err == nil {
		var m struct {
			Counts struct {
				Colleges  int `json:"colleges"`
				Terms     int `json:"terms"`
				Teachers  int `json:"teachers"`
				Courses   int `json:"courses"`
				Offerings int `json:"offerings"`
			} `json:"counts"`
		}
		if err := readJSONFile(manifestPath, &m); err != nil {
			return b, fmt.Errorf("read manifest.json: %w", err)
		}
		if m.Counts.Colleges > 0 && len(b.Colleges) != m.Counts.Colleges {
			return b, fmt.Errorf("colleges count mismatch: got %d want %d", len(b.Colleges), m.Counts.Colleges)
		}
		if m.Counts.Terms > 0 && len(b.Terms) != m.Counts.Terms {
			return b, fmt.Errorf("terms count mismatch: got %d want %d", len(b.Terms), m.Counts.Terms)
		}
		if m.Counts.Teachers > 0 && len(b.Teachers) != m.Counts.Teachers {
			return b, fmt.Errorf("teachers count mismatch: got %d want %d", len(b.Teachers), m.Counts.Teachers)
		}
		if m.Counts.Courses > 0 && len(b.Courses) != m.Counts.Courses {
			return b, fmt.Errorf("courses count mismatch: got %d want %d", len(b.Courses), m.Counts.Courses)
		}
		if m.Counts.Offerings > 0 && len(b.Offerings) != m.Counts.Offerings {
			return b, fmt.Errorf("offerings count mismatch: got %d want %d", len(b.Offerings), m.Counts.Offerings)
		}
	}
	return b, nil
}

// ImportSeedDir loads a release JSON directory and idempotently upserts it while honoring correction_pins.
func (s *Store) ImportSeedDir(ctx context.Context, dir, source string, now int64) (ImportSummary, error) {
	bundle, err := LoadSeedDir(dir)
	if err != nil {
		return ImportSummary{}, err
	}
	return s.ImportSeedBundle(ctx, bundle, source, now)
}

func offeringPinKey(teacherID, courseID, termID string) string {
	return teacherID + "|" + courseID + "|" + termID
}

func loadPinnedFieldsTx(ctx context.Context, tx *sql.Tx) (map[string]map[string]bool, error) {
	rows, err := tx.QueryContext(ctx, `SELECT target_table, target_id, field_name FROM correction_pins`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	pins := make(map[string]map[string]bool)
	for rows.Next() {
		var tbl, tid, field string
		if err := rows.Scan(&tbl, &tid, &field); err != nil {
			return nil, err
		}
		key := tbl + "\x00" + tid
		if pins[key] == nil {
			pins[key] = make(map[string]bool)
		}
		pins[key][field] = true
	}
	return pins, rows.Err()
}

func isPinned(pins map[string]map[string]bool, table, id, field string) bool {
	if m, ok := pins[table+"\x00"+id]; ok {
		return m[field]
	}
	return false
}

func (s *Store) ImportSeedBundle(ctx context.Context, b SeedBundle, source string, now int64) (ImportSummary, error) {
	var sum ImportSummary
	tx, err := s.writeDB.BeginTx(ctx, nil)
	if err != nil {
		return sum, err
	}
	defer func() { _ = tx.Rollback() }()

	pins, err := loadPinnedFieldsTx(ctx, tx)
	if err != nil {
		return sum, err
	}

	for _, c := range b.Colleges {
		aliases := c.Aliases
		if aliases == nil {
			aliases = []string{}
		}
		ab, _ := json.Marshal(aliases)
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO colleges (id, code, name, aliases_json, campus, created_at)
			 VALUES (?, ?, ?, ?, ?, ?)
			 ON CONFLICT(id) DO UPDATE SET
			     code = excluded.code,
			     name = excluded.name,
			     aliases_json = excluded.aliases_json,
			     campus = excluded.campus`,
			c.ID, c.Code, c.Name, string(ab), c.Campus, now,
		); err != nil {
			return sum, fmt.Errorf("upsert college %s: %w", c.ID, err)
		}
		sum.Colleges++
	}

	currentTermsInBatch := 0
	for _, term := range b.Terms {
		if term.IsCurrent {
			currentTermsInBatch++
		}
	}
	if currentTermsInBatch > 1 {
		return sum, fmt.Errorf("at most one term may have is_current=true, got %d", currentTermsInBatch)
	}
	if currentTermsInBatch == 1 {
		if _, err := tx.ExecContext(ctx, `UPDATE terms SET is_current = 0 WHERE is_current = 1`); err != nil {
			return sum, fmt.Errorf("clear previous current term: %w", err)
		}
	}

	for _, term := range b.Terms {
		isCur := 0
		if term.IsCurrent {
			isCur = 1
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO terms (id, code, year_term, is_current, created_at)
			 VALUES (?, ?, ?, ?, ?)
			 ON CONFLICT(id) DO UPDATE SET
			     code = excluded.code,
			     year_term = excluded.year_term,
			     is_current = excluded.is_current`,
			term.ID, term.Code, term.YearTerm, isCur, now,
		); err != nil {
			return sum, fmt.Errorf("upsert term %s: %w", term.ID, err)
		}
		sum.Terms++
	}

	for _, t := range b.Teachers {
		tags := t.Tags
		if tags == nil {
			tags = []string{}
		}
		tb, _ := json.Marshal(tags)
		srcID := ""
		if t.SourceID != nil {
			srcID = *t.SourceID
		}
		kind := string(domain.IdentityKindFromSourceID(srcID))

		var exists int
		err := tx.QueryRowContext(ctx, `SELECT 1 FROM teachers WHERE id = ?`, t.ID).Scan(&exists)
		if errors.Is(err, sql.ErrNoRows) {
			if _, err := tx.ExecContext(ctx,
				`INSERT INTO teachers (
					id, source_id, name, title, college_id, campus, identity_kind, tags_json,
					review_count, independent_reviewer_count, rating_public, rating_version, updated_at
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, 2, ?)`,
				t.ID, t.SourceID, t.Name, t.Title, t.CollegeID, t.Campus, kind, string(tb), now,
			); err != nil {
				return sum, fmt.Errorf("insert teacher %s: %w", t.ID, err)
			}
			sum.Teachers++
			continue
		} else if err != nil {
			return sum, err
		}

		// Preserve pinned fields and NEVER touch rating aggregates on re-import.
		if !isPinned(pins, "teachers", t.ID, "name") {
			if _, err := tx.ExecContext(ctx, `UPDATE teachers SET name = ?, updated_at = ? WHERE id = ?`, t.Name, now, t.ID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "teachers", t.ID, "title") {
			if _, err := tx.ExecContext(ctx, `UPDATE teachers SET title = ?, updated_at = ? WHERE id = ?`, t.Title, now, t.ID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "teachers", t.ID, "college_id") {
			if _, err := tx.ExecContext(ctx, `UPDATE teachers SET college_id = ?, updated_at = ? WHERE id = ?`, t.CollegeID, now, t.ID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "teachers", t.ID, "campus") {
			if _, err := tx.ExecContext(ctx, `UPDATE teachers SET campus = ?, updated_at = ? WHERE id = ?`, t.Campus, now, t.ID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "teachers", t.ID, "tags_json") {
			if _, err := tx.ExecContext(ctx, `UPDATE teachers SET tags_json = ?, identity_kind = ?, source_id = ?, updated_at = ? WHERE id = ?`,
				string(tb), kind, t.SourceID, now, t.ID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		sum.Teachers++
	}

	courseIDRemap := make(map[string]string)
	for _, c := range b.Courses {
		targetID := c.ID
		var exists int
		err := tx.QueryRowContext(ctx, `SELECT 1 FROM courses WHERE id = ?`, targetID).Scan(&exists)
		if errors.Is(err, sql.ErrNoRows) {
			if c.Code != nil && strings.TrimSpace(*c.Code) != "" {
				var existingID string
				cerr := tx.QueryRowContext(ctx, `SELECT id FROM courses WHERE code = ?`, strings.TrimSpace(*c.Code)).Scan(&existingID)
				if cerr == nil && existingID != "" {
					targetID = existingID
					courseIDRemap[c.ID] = existingID
				} else if cerr != nil && !errors.Is(cerr, sql.ErrNoRows) {
					return sum, cerr
				}
			}
		} else if err != nil {
			return sum, err
		}

		if _, mapped := courseIDRemap[c.ID]; errors.Is(err, sql.ErrNoRows) && !mapped {
			if _, err := tx.ExecContext(ctx,
				`INSERT INTO courses (id, code, name, college_id, created_at) VALUES (?, ?, ?, ?, ?)`,
				targetID, c.Code, c.Name, c.CollegeID, now,
			); err != nil {
				return sum, fmt.Errorf("insert course %s: %w", targetID, err)
			}
			sum.Courses++
			continue
		}

		if !isPinned(pins, "courses", targetID, "code") {
			if _, err := tx.ExecContext(ctx, `UPDATE courses SET code = ? WHERE id = ?`, c.Code, targetID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "courses", targetID, "name") {
			if _, err := tx.ExecContext(ctx, `UPDATE courses SET name = ? WHERE id = ?`, c.Name, targetID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		if !isPinned(pins, "courses", targetID, "college_id") {
			if _, err := tx.ExecContext(ctx, `UPDATE courses SET college_id = ? WHERE id = ?`, c.CollegeID, targetID); err != nil {
				return sum, err
			}
		} else {
			sum.PinnedSkipped++
		}
		sum.Courses++
	}

	for _, o := range b.Offerings {
		courseID := o.CourseID
		if mapped, ok := courseIDRemap[courseID]; ok {
			courseID = mapped
		}
		pinKey := offeringPinKey(o.TeacherID, courseID, o.TermID)
		if isPinned(pins, "course_offerings", pinKey, "relation") {
			sum.RemovedSkipped++
			continue
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO course_offerings (id, teacher_id, course_id, term_id, source_id, created_at)
			 VALUES (?, ?, ?, ?, ?, ?)
			 ON CONFLICT(teacher_id, course_id, term_id) DO UPDATE SET source_id = excluded.source_id`,
			o.ID, o.TeacherID, courseID, o.TermID, o.SourceID, now,
		); err != nil {
			return sum, fmt.Errorf("upsert offering %s: %w", o.ID, err)
		}
		sum.Offerings++
	}

	for i, batch := range b.Batches {
		batchID := batch.Dataset + ":" + batch.Checksum
		if len(batchID) > 120 {
			h := sha256.Sum256([]byte(batchID))
			batchID = "batch:" + hex.EncodeToString(h[:12])
		}
		counts := batch.Counts
		if len(counts) == 0 {
			counts = json.RawMessage(`{}`)
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT OR IGNORE INTO import_batches (id, dataset, source, checksum, summary_json, imported_at)
			 VALUES (?, ?, ?, ?, ?, ?)`,
			batchID, batch.Dataset, source, batch.Checksum, string(counts), now+int64(i),
		); err != nil {
			return sum, err
		}
		sum.BatchesRecorded++
	}

	// Record overall import batch summary.
	sb, _ := json.Marshal(sum)
	h := sha256.Sum256(sb)
	cs := hex.EncodeToString(h[:])
	overallID := fmt.Sprintf("seed:%d:%s", now, cs[:12])
	if _, err := tx.ExecContext(ctx,
		`INSERT OR IGNORE INTO import_batches (id, dataset, source, checksum, summary_json, imported_at)
		 VALUES (?, 'import-seed', ?, ?, ?, ?)`,
		overallID, source, cs, string(sb), now,
	); err != nil {
		return sum, err
	}

	if _, err := bumpCatalogVersionTx(ctx, tx, now); err != nil {
		return sum, err
	}
	if err := insertAuditTx(ctx, tx, "cli", "IMPORT_SEED", "catalog", overallID, "OK", now); err != nil {
		return sum, err
	}
	if err := tx.Commit(); err != nil {
		return sum, err
	}
	return sum, nil
}

func (s *Store) ListImportBatches(ctx context.Context, limit int) ([]ImportBatchView, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	rows, err := s.readDB.QueryContext(ctx,
		`SELECT id, dataset, source, checksum, summary_json, imported_at
		 FROM import_batches ORDER BY imported_at DESC LIMIT ?`,
		limit,
	)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]ImportBatchView, 0)
	for rows.Next() {
		var b ImportBatchView
		var raw string
		if err := rows.Scan(&b.ID, &b.Dataset, &b.Source, &b.Checksum, &raw, &b.ImportedAt); err != nil {
			return nil, err
		}
		b.SummaryJSON = json.RawMessage(raw)
		out = append(out, b)
	}
	return out, rows.Err()
}
