package main

import (
	"crypto/mldsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"os"
	"strings"
)

// ManifestContext binds ML-DSA-65 signatures exclusively to UPC Pocket update manifests.
const ManifestContext = "upcpocket-update-manifest-v1"

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "usage: pqc-update-sign <keygen|pubkey|sign|verify|gen-test-vector>")
		os.Exit(2)
	}
	var err error
	switch os.Args[1] {
	case "keygen":
		err = cmdKeygen(os.Args[2:])
	case "pubkey":
		err = cmdPubkey(os.Args[2:])
	case "sign":
		err = cmdSign(os.Args[2:])
	case "verify":
		err = cmdVerify(os.Args[2:])
	case "gen-test-vector":
		err = cmdGenTestVector()
	default:
		err = fmt.Errorf("unknown command: %s", os.Args[1])
	}
	if err != nil {
		fmt.Fprintf(os.Stderr, "pqc-update-sign: %v\n", err)
		os.Exit(1)
	}
}

func cmdKeygen(args []string) error {
	fs := flag.NewFlagSet("keygen", flag.ContinueOnError)
	privOut := fs.String("private-out", "", "path to write 32-byte hex seed (0600)")
	pubOut := fs.String("public-out", "", "path to write Base64 ML-DSA-65 public key")
	if err := fs.Parse(args); err != nil {
		return err
	}
	if *privOut == "" || *pubOut == "" {
		return errors.New("--private-out and --public-out are required")
	}
	sk, err := mldsa.GenerateKey(mldsa.MLDSA65())
	if err != nil {
		return err
	}
	seedHex := hex.EncodeToString(sk.Bytes()) + "\n"
	if err := os.WriteFile(*privOut, []byte(seedHex), 0o600); err != nil {
		return err
	}
	pkBytes := sk.PublicKey().Bytes()
	if len(pkBytes) != mldsa.MLDSA65PublicKeySize {
		return fmt.Errorf("unexpected public key size: %d", len(pkBytes))
	}
	pkB64 := base64.StdEncoding.EncodeToString(pkBytes) + "\n"
	if err := os.WriteFile(*pubOut, []byte(pkB64), 0o644); err != nil {
		return err
	}
	sum := sha256.Sum256(pkBytes)
	fmt.Printf("generated ML-DSA-65 keypair\n  publicKey : %s\n  publicSha : %s\n", *pubOut, hex.EncodeToString(sum[:]))
	return nil
}

func loadPrivateKey(path string) (*mldsa.PrivateKey, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	seed, err := hex.DecodeString(strings.TrimSpace(string(raw)))
	if err != nil {
		return nil, errors.New("invalid private key seed hex")
	}
	if len(seed) != mldsa.PrivateKeySize {
		return nil, fmt.Errorf("private key seed must be %d bytes, got %d", mldsa.PrivateKeySize, len(seed))
	}
	return mldsa.NewPrivateKey(mldsa.MLDSA65(), seed)
}

func loadPublicKey(path string) (*mldsa.PublicKey, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	der, err := base64.StdEncoding.DecodeString(strings.TrimSpace(string(raw)))
	if err != nil {
		return nil, errors.New("invalid public key base64")
	}
	if len(der) != mldsa.MLDSA65PublicKeySize {
		return nil, fmt.Errorf("public key must be %d bytes, got %d", mldsa.MLDSA65PublicKeySize, len(der))
	}
	return mldsa.NewPublicKey(mldsa.MLDSA65(), der)
}

func cmdPubkey(args []string) error {
	fs := flag.NewFlagSet("pubkey", flag.ContinueOnError)
	privPath := fs.String("private", "", "path to private seed hex file")
	if err := fs.Parse(args); err != nil {
		return err
	}
	if *privPath == "" {
		return errors.New("--private is required")
	}
	sk, err := loadPrivateKey(*privPath)
	if err != nil {
		return err
	}
	fmt.Println(base64.StdEncoding.EncodeToString(sk.PublicKey().Bytes()))
	return nil
}

func cmdSign(args []string) error {
	fs := flag.NewFlagSet("sign", flag.ContinueOnError)
	privPath := fs.String("private", "", "path to private seed hex file")
	inPath := fs.String("input", "", "input manifest bytes path")
	outPath := fs.String("output", "", "output raw signature path (3309 bytes)")
	if err := fs.Parse(args); err != nil {
		return err
	}
	if *privPath == "" || *inPath == "" || *outPath == "" {
		return errors.New("--private, --input, and --output are required")
	}
	sk, err := loadPrivateKey(*privPath)
	if err != nil {
		return err
	}
	msg, err := os.ReadFile(*inPath)
	if err != nil {
		return err
	}
	sig, err := sk.SignDeterministic(msg, &mldsa.Options{Context: ManifestContext})
	if err != nil {
		return err
	}
	if len(sig) != mldsa.MLDSA65SignatureSize {
		return fmt.Errorf("unexpected signature size: %d", len(sig))
	}
	return os.WriteFile(*outPath, sig, 0o644)
}

func cmdVerify(args []string) error {
	fs := flag.NewFlagSet("verify", flag.ContinueOnError)
	pubPath := fs.String("public", "", "path to Base64 ML-DSA-65 public key")
	inPath := fs.String("input", "", "input manifest bytes path")
	sigPath := fs.String("signature", "", "signature path (3309 bytes)")
	if err := fs.Parse(args); err != nil {
		return err
	}
	if *pubPath == "" || *inPath == "" || *sigPath == "" {
		return errors.New("--public, --input, and --signature are required")
	}
	pk, err := loadPublicKey(*pubPath)
	if err != nil {
		return err
	}
	msg, err := os.ReadFile(*inPath)
	if err != nil {
		return err
	}
	sig, err := os.ReadFile(*sigPath)
	if err != nil {
		return err
	}
	if len(sig) != mldsa.MLDSA65SignatureSize {
		return fmt.Errorf("signature must be %d bytes, got %d", mldsa.MLDSA65SignatureSize, len(sig))
	}
	if err := mldsa.Verify(pk, msg, sig, &mldsa.Options{Context: ManifestContext}); err != nil {
		return fmt.Errorf("ML-DSA-65 verification failed: %w", err)
	}
	fmt.Println("OK")
	return nil
}

func cmdGenTestVector() error {
	seed := sha256.Sum256([]byte("upcpocket-mldsa65-test-vector-v1"))
	sk, err := mldsa.NewPrivateKey(mldsa.MLDSA65(), seed[:])
	if err != nil {
		return err
	}
	payload := []byte("{\"schemaVersion\":1,\"packageName\":\"com.upcpocket.next\",\"versionName\":\"2.2.4\",\"versionCode\":101}\n")
	sig, err := sk.SignDeterministic(payload, &mldsa.Options{Context: ManifestContext})
	if err != nil {
		return err
	}
	emptySig, err := sk.SignDeterministic(nil, &mldsa.Options{Context: ManifestContext})
	if err != nil {
		return err
	}
	out := map[string]string{
		"context":              ManifestContext,
		"publicKeyBase64":      base64.StdEncoding.EncodeToString(sk.PublicKey().Bytes()),
		"payloadBase64":        base64.StdEncoding.EncodeToString(payload),
		"signatureBase64":      base64.StdEncoding.EncodeToString(sig),
		"emptySignatureBase64": base64.StdEncoding.EncodeToString(emptySig),
	}
	enc := json.NewEncoder(os.Stdout)
	enc.SetIndent("", "  ")
	return enc.Encode(out)
}
