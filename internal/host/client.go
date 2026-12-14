package host

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"sync"
	"time"
)

type Client struct {
	Base  string
	Token string
	HTTP  *http.Client
}

func NewClient(base, token string) *Client {
	return &Client{Base: strings.TrimRight(base, "/"), Token: token,
		HTTP: &http.Client{Timeout: 40 * time.Second, Transport: &poolTransport{cur: newTransport()}}}
}

func newTransport() *http.Transport {
	tr := http.DefaultTransport.(*http.Transport).Clone()
	tr.HTTP2 = &http.HTTP2Config{SendPingTimeout: 10 * time.Second, PingTimeout: 5 * time.Second}
	return tr
}

// poolTransport swaps in a fresh connection pool after any transport error.
// A timed-out HTTP/2 request only resets its stream, so a connection stranded
// by a route change (VPN up/down, WLAN switch) otherwise stays in the pool.
type poolTransport struct {
	mu  sync.Mutex
	cur *http.Transport
}

func (p *poolTransport) RoundTrip(req *http.Request) (*http.Response, error) {
	p.mu.Lock()
	tr := p.cur
	p.mu.Unlock()
	resp, err := tr.RoundTrip(req)
	if err != nil && (req.Context().Err() == nil || errors.Is(err, context.DeadlineExceeded)) {
		p.mu.Lock()
		if p.cur == tr {
			p.cur = newTransport()
			if tr.TLSClientConfig != nil {
				p.cur.TLSClientConfig = tr.TLSClientConfig.Clone()
			}
		}
		p.mu.Unlock()
		tr.CloseIdleConnections()
	}
	return resp, err
}

type HTTPError struct {
	Code int
	Msg  string
}

func (e *HTTPError) Error() string { return fmt.Sprintf("relay %d: %s", e.Code, e.Msg) }

// Do sends body as JSON and decodes a 2xx response into out. It returns the
// status code so callers can tell 200 from 204.
func (c *Client) Do(ctx context.Context, method, path string, body, out any) (int, error) {
	var rd io.Reader
	if body != nil {
		b, err := json.Marshal(body)
		if err != nil {
			return 0, err
		}
		rd = bytes.NewReader(b)
	}
	req, err := http.NewRequestWithContext(ctx, method, c.Base+path, rd)
	if err != nil {
		return 0, err
	}
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	if c.Token != "" {
		req.Header.Set("Authorization", "Bearer "+c.Token)
	}
	req.Header.Set("User-Agent", "pocketsudo-host")
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return 0, err
	}
	defer resp.Body.Close()
	if resp.StatusCode >= 300 {
		var e struct{ Error string }
		data, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		if json.Unmarshal(data, &e) != nil || e.Error == "" {
			e.Error = strings.TrimSpace(string(data))
		}
		return resp.StatusCode, &HTTPError{resp.StatusCode, e.Error}
	}
	if out != nil && resp.StatusCode != http.StatusNoContent {
		if err := json.NewDecoder(resp.Body).Decode(out); err != nil {
			return resp.StatusCode, err
		}
	}
	return resp.StatusCode, nil
}

// Raw sends body as-is (nil for none). out may be *[]byte for the raw
// response or any JSON target.
func (c *Client) Raw(ctx context.Context, method, path string, body []byte, out any) (int, error) {
	var rd io.Reader
	if body != nil {
		rd = bytes.NewReader(body)
	}
	req, err := http.NewRequestWithContext(ctx, method, c.Base+path, rd)
	if err != nil {
		return 0, err
	}
	req.Header.Set("Content-Type", "application/octet-stream")
	if c.Token != "" {
		req.Header.Set("Authorization", "Bearer "+c.Token)
	}
	hc := *c.HTTP
	hc.Timeout = 5 * time.Minute // files
	resp, err := hc.Do(req)
	if err != nil {
		return 0, err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 32<<20))
	if err != nil {
		return resp.StatusCode, err
	}
	if resp.StatusCode >= 300 {
		return resp.StatusCode, &HTTPError{resp.StatusCode, strings.TrimSpace(string(data))}
	}
	switch v := out.(type) {
	case nil:
	case *[]byte:
		*v = data
	default:
		if err := json.Unmarshal(data, v); err != nil {
			return resp.StatusCode, err
		}
	}
	return resp.StatusCode, nil
}
