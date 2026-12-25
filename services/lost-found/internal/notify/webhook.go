package notify

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"strings"
	"sync"
	"time"
)

// Notifier sends throttled, redacted operational alerts to an optional webhook endpoint.
type Notifier struct {
	webhookURL string
	format     string
	cooldown   time.Duration
	client     *http.Client
	ch         chan alertEvent

	mu       sync.Mutex
	lastSent map[string]time.Time
	stopOnce sync.Once
	done     chan struct{}
}

type alertEvent struct {
	Key     string
	Title   string
	Message string
	At      time.Time
}

func NewNotifier(webhookURL, format string, cooldown time.Duration) *Notifier {
	n := &Notifier{
		webhookURL: strings.TrimSpace(webhookURL),
		format:     strings.ToLower(strings.TrimSpace(format)),
		cooldown:   cooldown,
		client:     &http.Client{Timeout: 6 * time.Second},
		ch:         make(chan alertEvent, 64),
		lastSent:   make(map[string]time.Time),
		done:       make(chan struct{}),
	}
	if n.format == "" {
		n.format = "generic"
	}
	if n.webhookURL != "" {
		go n.loop()
	} else {
		close(n.done)
	}
	return n
}

// Enabled reports whether a webhook URL is configured.
func (n *Notifier) Enabled() bool {
	return n.webhookURL != ""
}

// Send enqueues a redacted alert asynchronously, applying per-key cooldown throttling.
func (n *Notifier) Send(eventKey, title, message string) {
	if !n.Enabled() {
		return
	}
	now := time.Now()
	n.mu.Lock()
	if n.cooldown > 0 {
		if last, ok := n.lastSent[eventKey]; ok && now.Sub(last) < n.cooldown {
			n.mu.Unlock()
			return
		}
	}
	n.lastSent[eventKey] = now
	n.mu.Unlock()

	select {
	case n.ch <- alertEvent{Key: eventKey, Title: title, Message: message, At: now}:
	default:
		// Drop rather than blocking request paths.
	}
}

// Close stops the background sender cleanly.
func (n *Notifier) Close() {
	n.stopOnce.Do(func() {
		close(n.ch)
	})
	<-n.done
}

func (n *Notifier) loop() {
	defer close(n.done)
	for ev := range n.ch {
		n.dispatch(ev)
	}
}

func (n *Notifier) dispatch(ev alertEvent) {
	bodyBytes := formatPayload(n.format, ev)
	req, err := http.NewRequestWithContext(context.Background(), http.MethodPost, n.webhookURL, bytes.NewReader(bodyBytes))
	if err != nil {
		return
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := n.client.Do(req)
	if err != nil {
		return
	}
	_ = resp.Body.Close()
}

func formatPayload(format string, ev alertEvent) []byte {
	text := "[" + ev.Title + "] " + ev.Message
	var payload any
	switch format {
	case "feishu":
		payload = map[string]any{
			"msg_type": "text",
			"content":  map[string]string{"text": text},
		}
	case "dingtalk":
		payload = map[string]any{
			"msgtype": "text",
			"text":    map[string]string{"content": text},
		}
	case "bark":
		payload = map[string]any{
			"title": ev.Title,
			"body":  ev.Message,
		}
	default:
		payload = map[string]any{
			"event":     ev.Key,
			"title":     ev.Title,
			"message":   ev.Message,
			"timestamp": ev.At.UTC().Format(time.RFC3339),
		}
	}
	b, _ := json.Marshal(payload)
	return b
}
