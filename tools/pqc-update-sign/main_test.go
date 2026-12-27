package main

import (
	"crypto/mldsa"
	"os"
	"path/filepath"
	"testing"
)

func TestKeygenSignVerifyAndTamperRejection(t *testing.T) {
	dir := t.TempDir()
	priv := filepath.Join(dir, "mldsa65.key")
	pub := filepath.Join(dir, "mldsa65.pub.b64")
	msg := filepath.Join(dir, "update-next.json")
	sig := filepath.Join(dir, "update-next.mldsa.sig")

	if err := cmdKeygen([]string{"--private-out", priv, "--public-out", pub}); err != nil {
		t.Fatal(err)
	}
	sk, err := loadPrivateKey(priv)
	if err != nil {
		t.Fatal(err)
	}
	pk, err := loadPublicKey(pub)
	if err != nil {
		t.Fatal(err)
	}
	payload := []byte(`{"schemaVersion":1,"versionCode":101}`)
	if err := writeTestFile(msg, payload); err != nil {
		t.Fatal(err)
	}
	if err := cmdSign([]string{"--private", priv, "--input", msg, "--output", sig}); err != nil {
		t.Fatal(err)
	}
	if err := cmdVerify([]string{"--public", pub, "--input", msg, "--signature", sig}); err != nil {
		t.Fatal(err)
	}

	// Wrong context must fail.
	rawSig, _ := readTestFile(sig)
	if err := mldsa.Verify(pk, payload, rawSig, &mldsa.Options{Context: "wrong-context"}); err == nil {
		t.Fatal("expected wrong context rejection")
	}
	// Public key derived from private key matches saved pub.
	if !sk.PublicKey().Equal(pk) {
		t.Fatal("derived public key mismatch")
	}
}

func writeTestFile(path string, data []byte) error {
	return os.WriteFile(path, data, 0o600)
}

func readTestFile(path string) ([]byte, error) {
	return os.ReadFile(path)
}
