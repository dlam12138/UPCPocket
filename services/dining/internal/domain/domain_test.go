package domain

import (
	"errors"
	"math"
	"strings"
	"testing"
)

func TestNormalizeAndValidateEmail(t *testing.T) {
	allowed := []string{"s.upc.edu.cn", "upc.edu.cn"}

	tests := []struct {
		name    string
		input   string
		want    string
		wantErr error
	}{
		{"student valid uppercase", "  Student.01@S.UPC.EDU.CN ", "student.01@s.upc.edu.cn", nil},
		{"faculty valid", "teacher_2@upc.edu.cn", "teacher_2@upc.edu.cn", nil},
		{"reject plus alias", "stu+1@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject double dot", "stu..1@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject leading dot", ".stu@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject trailing dot", "stu.@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject foreign domain", "stu@gmail.com", "", ErrEmailDomainNotAllowed},
		{"reject subdomain spoof", "stu@evil.s.upc.edu.cn", "", ErrEmailDomainNotAllowed},
		{"reject suffix spoof", "stu@fakes.upc.edu.cn", "", ErrEmailDomainNotAllowed},
		{"reject whitespace inside", "stu dent@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject too long", strings.Repeat("a", 65) + "@s.upc.edu.cn", "", ErrValidationFailed},
		{"reject empty", "", "", ErrValidationFailed},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got, _, err := NormalizeAndValidateEmail(tc.input, allowed)
			if !errors.Is(err, tc.wantErr) {
				t.Fatalf("err = %v, want %v", err, tc.wantErr)
			}
			if got != tc.want {
				t.Fatalf("got %q, want %q", got, tc.want)
			}
		})
	}
}

func TestValidateReviewInput(t *testing.T) {
	price := 13.56
	in := &ReviewInput{
		TasteScore:      5,
		ValueScore:      4,
		SpeedScore:      3,
		Content:         "味道很赞，出餐速度也比较快。",
		SpentYuan:       &price,
		RecommendedDish: "招牌烤肉饭",
	}
	if err := ValidateReviewInput(in); err != nil {
		t.Fatalf("expected valid review, got %v", err)
	}
	if in.SpentYuan == nil || math.Abs(*in.SpentYuan-13.6) > 1e-9 {
		t.Fatalf("expected rounded price 13.6, got %v", in.SpentYuan)
	}
	if got := ComputeOverallScore(5, 4, 3); got != 4.0 {
		t.Fatalf("overall score = %v, want 4.0", got)
	}

	short := &ReviewInput{TasteScore: 4, ValueScore: 4, SpeedScore: 4, Content: "太短"}
	if !errors.Is(ValidateReviewInput(short), ErrValidationFailed) {
		t.Fatal("expected short content rejected")
	}

	badScore := &ReviewInput{TasteScore: 6, ValueScore: 4, SpeedScore: 4, Content: "菜品很不错啊"}
	if !errors.Is(ValidateReviewInput(badScore), ErrValidationFailed) {
		t.Fatal("expected out-of-range score rejected")
	}

	badPrice := 999.0
	overPrice := &ReviewInput{TasteScore: 4, ValueScore: 4, SpeedScore: 4, Content: "菜品很不错啊", SpentYuan: &badPrice}
	if !errors.Is(ValidateReviewInput(overPrice), ErrValidationFailed) {
		t.Fatal("expected out-of-range price rejected")
	}
}

func TestValidateOTPAndNicknameAndPassword(t *testing.T) {
	if got, err := ValidateOTPCode(" 012345 "); err != nil || got != "012345" {
		t.Fatalf("unexpected otp result: %q %v", got, err)
	}
	if _, err := ValidateOTPCode("12ab56"); err == nil {
		t.Fatal("expected non-digit otp rejected")
	}
	if _, err := ValidateNickname("珠山干饭人"); err != nil {
		t.Fatalf("unexpected nickname err: %v", err)
	}
	if _, err := ValidateNickname("a"); err == nil {
		t.Fatal("expected 1-char nickname rejected")
	}
	if err := ValidatePassword("short"); err == nil {
		t.Fatal("expected short password rejected")
	}
	if err := ValidatePassword("SafeDining#2026"); err != nil {
		t.Fatalf("unexpected password err: %v", err)
	}
}

func TestCategoriesAndTopTypes(t *testing.T) {
	for _, cat := range []string{"SELF", "RICE", "NOODLE", "DRINK", "SNACK", "MALATANG", "HALAL", "CLOSED", "EMPTY", "OTHER", "malatang", "snack"} {
		if !IsValidCategory(cat) {
			t.Fatalf("expected category %q valid", cat)
		}
	}
	if IsValidCategory("UNKNOWN_CAT") {
		t.Fatal("expected UNKNOWN_CAT invalid")
	}
	for _, tt := range []string{"self", "row4", "row5", "none", "ROW5"} {
		if !IsValidTopType(tt) {
			t.Fatalf("expected topType %q valid", tt)
		}
	}
	for _, bad := range []string{"", "row3", "grid"} {
		if IsValidTopType(bad) {
			t.Fatalf("expected topType %q invalid", bad)
		}
	}
}
