package domain

import (
	"math"
	"testing"
	"time"
)

func fptr(v float64) *float64 { return &v }

func TestValidateSixDimensions(t *testing.T) {
	valid := SixDimensions{
		AttendanceStrictness: fptr(4.0),
		GradingLeniency:      fptr(4.5),
		EffortMatters:        fptr(5.0),
		WorkloadDifficulty:   fptr(4.2),
		Approachability:      fptr(4.8),
		TeachingQuality:      fptr(4.1),
	}
	if err := ValidateSixDimensions(valid); err != nil {
		t.Fatalf("expected valid dimensions, got %v", err)
	}
	if got := valid.Overall(); math.Abs(got-4.4) > 1e-9 {
		t.Fatalf("unexpected overall: %v", got)
	}

	cases := []struct {
		name string
		d    SixDimensions
	}{
		{"missing_field", SixDimensions{AttendanceStrictness: fptr(4.5), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5)}},
		{"too_low", SixDimensions{AttendanceStrictness: fptr(3.9), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5), TeachingQuality: fptr(4.5)}},
		{"too_high", SixDimensions{AttendanceStrictness: fptr(5.1), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5), TeachingQuality: fptr(4.5)}},
		{"two_decimals_4_15", SixDimensions{AttendanceStrictness: fptr(4.15), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5), TeachingQuality: fptr(4.5)}},
		{"nan", SixDimensions{AttendanceStrictness: fptr(math.NaN()), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5), TeachingQuality: fptr(4.5)}},
		{"inf", SixDimensions{AttendanceStrictness: fptr(math.Inf(1)), GradingLeniency: fptr(4.5), EffortMatters: fptr(4.5), WorkloadDifficulty: fptr(4.5), Approachability: fptr(4.5), TeachingQuality: fptr(4.5)}},
	}
	for _, tc := range cases {
		if err := ValidateSixDimensions(tc.d); err == nil {
			t.Fatalf("case %s: expected error", tc.name)
		}
	}
}

func TestValidateSafeIDAndWeekBucket(t *testing.T) {
	if err := ValidateSafeID("upc:cce-c19254-a365302"); err != nil {
		t.Fatalf("valid teacher id failed: %v", err)
	}
	for _, bad := range []string{"", "__meta", "../x", "a/b", "a\\b", "bad\x00id"} {
		if err := ValidateSafeID(bad); err == nil {
			t.Fatalf("expected error for id %q", bad)
		}
	}
	// Sunday 2026-12-27 10:00 CST belongs to week starting Monday 2026-12-21.
	sun := time.Date(2026, 12, 27, 2, 0, 0, 0, time.UTC).Unix()
	if got := WeekBucket(sun); got != "2026-12-21" {
		t.Fatalf("WeekBucket(Sun) = %q, want 2026-12-21", got)
	}
	// Monday 2026-12-28 00:01 CST belongs to week starting 2026-12-28.
	mon := time.Date(2026, 12, 27, 16, 1, 0, 0, time.UTC).Unix()
	if got := WeekBucket(mon); got != "2026-12-28" {
		t.Fatalf("WeekBucket(Mon) = %q, want 2026-12-28", got)
	}
}

func TestIdentityKindFromSourceID(t *testing.T) {
	if got := IdentityKindFromSourceID("tt-12345"); got != IdentityKindTimetableUnitName {
		t.Fatalf("got %s", got)
	}
	if got := IdentityKindFromSourceID("cce-c19254"); got != IdentityKindOfficialProfile {
		t.Fatalf("got %s", got)
	}
}
