package store

import (
	"context"
	"errors"
	"path/filepath"
	"testing"
	"time"

	"github.com/dlam12138/UPCPocket/services/lost-found/internal/domain"
	"github.com/dlam12138/UPCPocket/services/lost-found/internal/security"
)

func TestStoreLifecycleExpirySearchAndReports(t *testing.T) {
	st, err := Open(filepath.Join(t.TempDir(), "lostfound.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()

	ctx := context.Background()
	now := time.Date(2026, 12, 25, 8, 0, 0, 0, time.UTC).Unix()
	tok := security.GenerateManageToken()
	postID := security.NewUUID()
	imgID := security.NewUUID()

	err = st.CreatePost(ctx, NewPostParams{
		ID: postID,
		Input: domain.NormalizedCreatePost{
			Type:        domain.PostTypeLost,
			Campus:      domain.CampusTangdaowan,
			Category:    domain.CategoryCampusCard,
			Title:       "丢失校园卡",
			Description: "蓝色卡套",
			Location:    "南教 101",
			Contact:     "SECRET_PHONE_13800001111",
		},
		Status:          domain.StatusPublished,
		ManageTokenHash: security.HashManageToken(tok),
		IPHash:          "ip-owner",
		SubnetHash:      "sub-owner",
		CreatedAt:       now,
		ExpiresAt:       now + 7*24*3600,
		Images: []PostImageRecord{{
			ID:                 imgID,
			SortOrder:          0,
			SHA256:             "abc",
			MimeType:           "image/jpeg",
			Width:              800,
			Height:             600,
			SizeBytes:          1000,
			ThumbSizeBytes:     200,
			StorageRelPath:     "20261225/a-full.jpg",
			ThumbRelPath:       "20261225/a-thumb.jpg",
			ModerationState:    "PASS",
			ModerationProvider: "noop",
			CreatedAt:          now,
		}},
	})
	if err != nil {
		t.Fatal(err)
	}

	// Search must NOT match contact strings.
	items, _, err := st.ListPublicPosts(ctx, ListPublicParams{Query: "13800001111", Now: now})
	if err != nil || len(items) != 0 {
		t.Fatalf("contact must not be searchable, got len=%d err=%v", len(items), err)
	}

	// Normal search returns summary without contact field.
	items, _, err = st.ListPublicPosts(ctx, ListPublicParams{Query: "校园卡", Now: now})
	if err != nil || len(items) != 1 || !items[0].HasContact || items[0].ImageCount != 1 {
		t.Fatalf("unexpected list result: %+v err=%v", items, err)
	}

	// Report deduplication and automatic fold at threshold 3.
	if folded, err := st.CreateReport(ctx, postID, "rep1", domain.ReportReasonSpam, "a", 3, now); err != nil || folded {
		t.Fatalf("report 1 failed: folded=%v err=%v", folded, err)
	}
	if _, err := st.CreateReport(ctx, postID, "rep1", domain.ReportReasonSpam, "dup", 3, now); !errors.Is(err, ErrAlreadyReported) {
		t.Fatalf("expected ErrAlreadyReported, got %v", err)
	}
	if folded, err := st.CreateReport(ctx, postID, "rep2", domain.ReportReasonScam, "", 3, now); err != nil || folded {
		t.Fatalf("report 2 failed: folded=%v err=%v", folded, err)
	}
	if folded, err := st.CreateReport(ctx, postID, "rep3", domain.ReportReasonPrivacy, "", 3, now); err != nil || !folded {
		t.Fatalf("report 3 should fold post: folded=%v err=%v", folded, err)
	}

	// Folded post is hidden from public detail.
	if _, err := st.GetPublicPost(ctx, postID, now); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected folded post hidden, got %v", err)
	}

	// BatchMyPostStatus hides wrong tokens as EXPIRED.
	statuses, err := st.BatchMyPostStatus(ctx, []MyPostStatusRequest{
		{ID: postID, ManageToken: tok},
		{ID: postID, ManageToken: "wrong-token"},
	}, now)
	if err != nil || len(statuses) != 2 {
		t.Fatalf("unexpected batch status: %+v err=%v", statuses, err)
	}
	if statuses[0].Status != domain.StatusFoldedByReports || statuses[1].Status != domain.StatusExpired {
		t.Fatalf("unexpected status mapping: %+v", statuses)
	}

	// Advance clock past 7 days: cleanup deletes post and returns both image paths.
	after7 := now + 7*24*3600 + 1
	res, err := st.RunCleanup(ctx, after7)
	if err != nil {
		t.Fatal(err)
	}
	if res.DeletedPosts != 1 || len(res.DeletedPaths) != 2 {
		t.Fatalf("expected 1 post and 2 image paths deleted, got %+v", res)
	}
}
