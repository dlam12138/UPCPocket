package mailer

import (
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"mime"
	"net"
	"net/smtp"
	"strings"
	"sync"
	"time"

	"github.com/dlam12138/UPCPocket/services/dining/internal/config"
	"github.com/dlam12138/UPCPocket/services/dining/internal/domain"
	"github.com/dlam12138/UPCPocket/services/dining/internal/security"
	"github.com/dlam12138/UPCPocket/services/dining/internal/store"
)

var (
	ErrSMTPQuotaExceeded = errors.New("smtp daily quota exceeded")
	ErrSMTPUnavailable   = errors.New("smtp unavailable")
)

type Mailer interface {
	Name() string
	SendOTP(ctx context.Context, toEmail string, purpose domain.OTPPurpose, code string, ttlMinutes int) error
}

// NoopMailer accepts emails without network traffic (for local dev/tests). It never logs OTP codes.
type NoopMailer struct {
	mu      sync.Mutex
	OnSend  func(toEmail string, purpose domain.OTPPurpose, code string)
	SentCnt int
}

func (m *NoopMailer) Name() string { return "noop" }

func (m *NoopMailer) SendOTP(_ context.Context, toEmail string, purpose domain.OTPPurpose, code string, _ int) error {
	m.mu.Lock()
	m.SentCnt++
	fn := m.OnSend
	m.mu.Unlock()
	if fn != nil {
		fn(toEmail, purpose, code)
	}
	return nil
}

// SMTPMailer sends UTF-8 OTP emails using Go stdlib net/smtp with mandatory TLS (implicit or STARTTLS).
type SMTPMailer struct {
	Host     string
	Port     int
	TLSMode  string // implicit | starttls
	Username string
	Password string
	From     string
	Timeout  time.Duration
}

func (m *SMTPMailer) Name() string { return "smtp" }

func hasHeaderBreak(s string) bool {
	return strings.ContainsAny(s, "\r\n\x00")
}

func (m *SMTPMailer) SendOTP(ctx context.Context, toEmail string, purpose domain.OTPPurpose, code string, ttlMinutes int) error {
	if hasHeaderBreak(toEmail) || hasHeaderBreak(m.From) {
		return ErrSMTPUnavailable
	}
	if m.Host == "" || m.From == "" || m.Port <= 0 {
		return ErrSMTPUnavailable
	}
	if m.TLSMode != "implicit" && m.TLSMode != "starttls" {
		return ErrSMTPUnavailable
	}

	timeout := m.Timeout
	if timeout <= 0 {
		timeout = 15 * time.Second
	}
	addr := fmt.Sprintf("%s:%d", m.Host, m.Port)
	tlsCfg := &tls.Config{
		ServerName: m.Host,
		MinVersion: tls.VersionTLS12,
	}

	dialer := &net.Dialer{Timeout: timeout}
	var conn net.Conn
	var err error
	if m.TLSMode == "implicit" {
		td := &tls.Dialer{NetDialer: dialer, Config: tlsCfg}
		conn, err = td.DialContext(ctx, "tcp", addr)
	} else {
		conn, err = dialer.DialContext(ctx, "tcp", addr)
	}
	if err != nil {
		return ErrSMTPUnavailable
	}
	deadline := time.Now().Add(timeout)
	if ctxDeadline, ok := ctx.Deadline(); ok && ctxDeadline.Before(deadline) {
		deadline = ctxDeadline
	}
	_ = conn.SetDeadline(deadline)

	client, err := smtp.NewClient(conn, m.Host)
	if err != nil {
		_ = conn.Close()
		return ErrSMTPUnavailable
	}
	defer func() { _ = client.Close() }()

	if m.TLSMode == "starttls" {
		if ok, _ := client.Extension("STARTTLS"); !ok {
			return ErrSMTPUnavailable
		}
		if err := client.StartTLS(tlsCfg); err != nil {
			return ErrSMTPUnavailable
		}
	}

	if m.Username != "" && m.Password != "" {
		auth := smtp.PlainAuth("", m.Username, m.Password, m.Host)
		if err := client.Auth(auth); err != nil {
			return ErrSMTPUnavailable
		}
	}

	if err := client.Mail(m.From); err != nil {
		return ErrSMTPUnavailable
	}
	if err := client.Rcpt(toEmail); err != nil {
		return ErrSMTPUnavailable
	}
	w, err := client.Data()
	if err != nil {
		return ErrSMTPUnavailable
	}

	msg := buildOTPMessage(m.From, toEmail, purpose, code, ttlMinutes, time.Now().UTC())
	if _, err := w.Write([]byte(msg)); err != nil {
		_ = w.Close()
		return ErrSMTPUnavailable
	}
	if err := w.Close(); err != nil {
		return ErrSMTPUnavailable
	}
	_ = client.Quit()
	return nil
}

func buildOTPMessage(from, to string, purpose domain.OTPPurpose, code string, ttlMinutes int, now time.Time) string {
	purposeText := "注册账号"
	if purpose == domain.OTPPurposeResetPassword {
		purposeText = "重置密码"
	}
	fromDomain := "mail.upcpocket.cn"
	if _, d, ok := strings.Cut(from, "@"); ok && strings.TrimSpace(d) != "" {
		fromDomain = strings.TrimSpace(d)
	}
	fromHeader := fmt.Sprintf("%s <%s>", mime.QEncoding.Encode("utf-8", "UPC Pocket 食堂评价"), from)
	msgID := fmt.Sprintf("<%s@%s>", security.RandomHex(16), fromDomain)
	subject := mime.QEncoding.Encode("utf-8", "UPC Pocket 食堂评价验证码")
	body := fmt.Sprintf(
		"你好：\r\n\r\n你正在进行 UPC Pocket 食堂评价【%s】操作，本次 6 位验证码为：%s\r\n"+
			"有效期 %d 分钟，请勿转发给他人。\r\n\r\n"+
			"安全提示：食堂评价账号与学校统一身份认证（CAS）完全独立，建议设置独立密码。\r\n"+
			"如非本人操作，请忽略此邮件。\r\n",
		purposeText, code, ttlMinutes,
	)
	return strings.Join([]string{
		"From: " + fromHeader,
		"To: " + to,
		"Subject: " + subject,
		"Date: " + now.UTC().Format(time.RFC1123Z),
		"Message-ID: " + msgID,
		"MIME-Version: 1.0",
		"Content-Type: text/plain; charset=UTF-8",
		"",
		body,
	}, "\r\n")
}

// GuardedMailer enforces the atomic daily SMTP cost-bomb quota and emits redacted 80%/100% alerts.
type GuardedMailer struct {
	inner   Mailer
	store   *store.Store
	onAlert func(key, title, message string)
	nowFn   func() time.Time
}

func NewGuardedMailer(inner Mailer, st *store.Store, onAlert func(key, title, message string)) *GuardedMailer {
	return &GuardedMailer{
		inner:   inner,
		store:   st,
		onAlert: onAlert,
		nowFn:   time.Now,
	}
}

func (g *GuardedMailer) SetClock(nowFn func() time.Time) {
	g.nowFn = nowFn
}

func (g *GuardedMailer) Available() bool {
	return g.inner != nil && g.inner.Name() == "smtp"
}

func (g *GuardedMailer) ProviderName() string {
	if g.inner == nil {
		return "none"
	}
	return g.inner.Name()
}

func (g *GuardedMailer) SendOTP(ctx context.Context, toEmail string, purpose domain.OTPPurpose, code string, ttlMinutes int, dailyCap int) error {
	now := g.nowFn()
	key := store.SMTPQuotaKey(now)
	allowed, used, err := g.store.TryConsumeQuota(ctx, key, now.Unix(), dailyCap)
	if err != nil {
		return ErrSMTPUnavailable
	}
	if !allowed {
		if g.onAlert != nil {
			g.onAlert("smtp_quota_exceeded", "食堂评价邮件配额已熔断", "今日 SMTP 发信量已达上限，已暂停下发验证码。")
		}
		return ErrSMTPQuotaExceeded
	}
	if dailyCap > 0 && g.onAlert != nil && used*100 >= dailyCap*80 && used < dailyCap {
		g.onAlert("smtp_quota_80", "食堂评价邮件配额接近上限", fmt.Sprintf("今日 SMTP 发信已使用 %d/%d。", used, dailyCap))
	}
	if err := g.inner.SendOTP(ctx, toEmail, purpose, code, ttlMinutes); err != nil {
		return ErrSMTPUnavailable
	}
	return nil
}

func BuildMailer(cfg config.Config) Mailer {
	if cfg.MailerProvider == "smtp" {
		return &SMTPMailer{
			Host:     cfg.SMTPHost,
			Port:     cfg.SMTPPort,
			TLSMode:  cfg.SMTPTLSMode,
			Username: cfg.SMTPUsername,
			Password: cfg.SMTPPassword,
			From:     cfg.SMTPFrom,
			Timeout:  cfg.SMTPTimeout,
		}
	}
	return &NoopMailer{}
}
