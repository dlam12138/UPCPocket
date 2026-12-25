package domain

import (
	"strings"
	"testing"
	"time"
)

func TestValidateCreatePostInput(t *testing.T) {
	now := time.Date(2026, 12, 25, 10, 0, 0, 0, time.UTC)

	t.Run("lost requires contact", func(t *testing.T) {
		_, err := ValidateCreatePostInput(CreatePostInput{
			Type:           PostTypeLost,
			Campus:         CampusTangdaowan,
			Category:       CategoryCampusCard,
			Title:          "丢失校园卡",
			Location:       "南教 101",
			PickupLocation: "前台",
		}, now)
		if err == nil {
			t.Fatal("expected error when LOST has no contact")
		}
	})

	t.Run("lost clears pickup location", func(t *testing.T) {
		got, err := ValidateCreatePostInput(CreatePostInput{
			Type:           PostTypeLost,
			Campus:         CampusTangdaowan,
			Category:       CategoryCampusCard,
			Title:          "丢失校园卡",
			Location:       "南教 101",
			Contact:        "vx: test123",
			PickupLocation: "should-be-cleared",
		}, now)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if got.PickupLocation != "" {
			t.Fatalf("expected pickupLocation empty for LOST, got %q", got.PickupLocation)
		}
	})

	t.Run("found allows pickupLocation only", func(t *testing.T) {
		got, err := ValidateCreatePostInput(CreatePostInput{
			Type:           PostTypeFound,
			Campus:         CampusGuzhenkou,
			Category:       CategoryKeys,
			Title:          "捡到一串钥匙",
			Location:       "图书馆二楼",
			PickupLocation: "图书馆二楼服务台",
		}, now)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if got.Contact != "" || got.PickupLocation != "图书馆二楼服务台" {
			t.Fatalf("unexpected normalized values: %+v", got)
		}
	})

	t.Run("found rejects missing both contact and pickupLocation", func(t *testing.T) {
		_, err := ValidateCreatePostInput(CreatePostInput{
			Type:     PostTypeFound,
			Campus:   CampusGuzhenkou,
			Category: CategoryOther,
			Title:    "捡到水杯",
			Location: "食堂门口",
		}, now)
		if err == nil {
			t.Fatal("expected error when FOUND lacks both contact and pickupLocation")
		}
	})

	t.Run("chinese rune length bounds", func(t *testing.T) {
		title60 := strings.Repeat("卡", 60)
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:     PostTypeLost,
			Campus:   CampusTangdaowan,
			Category: CategoryCampusCard,
			Title:    title60,
			Location: "操场",
			Contact:  "QQ123456",
		}, now); err != nil {
			t.Fatalf("60-rune Chinese title should pass: %v", err)
		}
		title61 := strings.Repeat("卡", 61)
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:     PostTypeLost,
			Campus:   CampusTangdaowan,
			Category: CategoryCampusCard,
			Title:    title61,
			Location: "操场",
			Contact:  "QQ123456",
		}, now); err == nil {
			t.Fatal("61-rune title should fail")
		}
	})

	t.Run("rejects control chars and newlines in title", func(t *testing.T) {
		_, err := ValidateCreatePostInput(CreatePostInput{
			Type:     PostTypeLost,
			Campus:   CampusTangdaowan,
			Category: CategoryKeys,
			Title:    "钥匙\n换行",
			Location: "宿舍",
			Contact:  "wx1234",
		}, now)
		if err == nil {
			t.Fatal("expected error for newline in title")
		}
		_, err = ValidateCreatePostInput(CreatePostInput{
			Type:        PostTypeLost,
			Campus:      CampusTangdaowan,
			Category:    CategoryKeys,
			Title:       "钥匙",
			Description: "说明\x00控制字符",
			Location:    "宿舍",
			Contact:     "wx1234",
		}, now)
		if err == nil {
			t.Fatal("expected error for NUL byte in description")
		}
	})

	t.Run("occurredAt bounds", func(t *testing.T) {
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:       PostTypeLost,
			Campus:     CampusTangdaowan,
			Category:   CategoryKeys,
			Title:      "钥匙",
			Location:   "宿舍",
			Contact:    "wx1234",
			OccurredAt: "今天上午 10 点",
		}, now); err != nil {
			t.Fatalf("natural text occurredAt should pass: %v", err)
		}
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:       PostTypeLost,
			Campus:     CampusTangdaowan,
			Category:   CategoryKeys,
			Title:      "钥匙",
			Location:   "宿舍",
			Contact:    "wx1234",
			OccurredAt: "2026-12-24",
		}, now); err != nil {
			t.Fatalf("valid date occurredAt should pass: %v", err)
		}
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:       PostTypeLost,
			Campus:     CampusTangdaowan,
			Category:   CategoryKeys,
			Title:      "钥匙",
			Location:   "宿舍",
			Contact:    "wx1234",
			OccurredAt: strings.Repeat("时", 41),
		}, now); err == nil {
			t.Fatal("occurredAt over 40 runes should fail")
		}
		if _, err := ValidateCreatePostInput(CreatePostInput{
			Type:       PostTypeLost,
			Campus:     CampusTangdaowan,
			Category:   CategoryKeys,
			Title:      "钥匙",
			Location:   "宿舍",
			Contact:    "wx1234",
			OccurredAt: "今天\n上午",
		}, now); err == nil {
			t.Fatal("occurredAt with newline should fail")
		}
	})
}

func TestValidateReportInput(t *testing.T) {
	if _, err := ValidateReportInput(ReportReason("BAD"), ""); err == nil {
		t.Fatal("expected error for invalid reason")
	}
	note, err := ValidateReportInput(ReportReasonSpam, "  广告刷屏  ")
	if err != nil || note != "广告刷屏" {
		t.Fatalf("unexpected report result: note=%q err=%v", note, err)
	}
}
