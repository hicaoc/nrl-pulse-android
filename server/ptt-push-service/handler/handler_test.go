package handler

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"

	"ptt-push-service/config"
	"ptt-push-service/push"
	"ptt-push-service/store"

	"github.com/gin-gonic/gin"
)

const channelUUID = "00000000-0000-0000-0000-000000000042"

type memoryStore struct {
	mu           sync.Mutex
	registered   []store.Token
	tokens       []store.Token
	removed      []string
	unregistered int
}

func (s *memoryStore) RegisterToken(ctx context.Context, server, user string, token store.Token) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.registered = append(s.registered, token)
	return nil
}
func (s *memoryStore) UnregisterToken(ctx context.Context, server, user string) error {
	s.unregistered++
	return nil
}
func (s *memoryStore) RemoveToken(ctx context.Context, server, user, platform, token string) error {
	s.removed = append(s.removed, user+":"+token)
	return nil
}
func (s *memoryStore) GetGroupTokens(ctx context.Context, server, group, exclude string) ([]store.Token, error) {
	var result []store.Token
	for _, token := range s.tokens {
		if token.UserID != exclude {
			result = append(result, token)
		}
	}
	return result, nil
}
func (s *memoryStore) Close() error { return nil }

type fakeSender struct {
	platform string
	failures map[string]error
	mu       sync.Mutex
	payloads []push.Payload
}

func (s *fakeSender) Platform() string { return s.platform }
func (s *fakeSender) Send(ctx context.Context, token string, payload push.Payload) error {
	s.mu.Lock()
	s.payloads = append(s.payloads, payload)
	s.mu.Unlock()
	return s.failures[token]
}

func testRouter(t *testing.T, tokenStore *memoryStore, sender push.Sender) (*gin.Engine, *httptest.Server, *config.Config) {
	t.Helper()
	gin.SetMode(gin.TestMode)
	ptt := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/user/info" || r.Header.Get("x-token") != "access" {
			http.Error(w, "no", 401)
			return
		}
		_, _ = w.Write([]byte(`{"code":20000,"data":{"id":7,"group_id":42}}`))
	}))
	t.Cleanup(ptt.Close)
	cfg := &config.Config{Auth: config.AuthConfig{PTTServerURL: ptt.URL, AllowedServers: []string{ptt.URL}, InternalKey: "internal"}}
	senders := map[string]push.Sender{}
	if sender != nil {
		senders[sender.Platform()] = sender
	}
	return NewRouter(NewHandler(tokenStore, senders, cfg)), ptt, cfg
}

func request(router http.Handler, method, path, body string, headers map[string]string) *httptest.ResponseRecorder {
	req := httptest.NewRequest(method, path, strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	for key, value := range headers {
		req.Header.Set(key, value)
	}
	response := httptest.NewRecorder()
	router.ServeHTTP(response, req)
	return response
}

func TestRegisterPlatformValidationAndCurrentGroupAuthorization(t *testing.T) {
	store := &memoryStore{}
	router, _, _ := testRouter(t, store, nil)
	headers := map[string]string{"x-token": "access"}
	android := fmt.Sprintf(`{"push_token":%q,"channel_uuid":%q,"group_id":"42","platform":"android"}`, "not:hex_but-a-valid-fcm-token-1234567890", channelUUID)
	if response := request(router, "POST", "/push/token/register", android, headers); response.Code != 200 {
		t.Fatalf("android register: %d %s", response.Code, response.Body.String())
	}
	if len(store.registered) != 1 || store.registered[0].Platform != "android" || store.registered[0].GroupID != "42" {
		t.Fatalf("registration: %#v", store.registered)
	}
	badAPNs := fmt.Sprintf(`{"push_token":"not-hex","channel_uuid":%q,"group_id":"42","platform":"ios"}`, channelUUID)
	if response := request(router, "POST", "/push/token/register", badAPNs, headers); response.Code != 400 {
		t.Fatalf("invalid APNs accepted: %d", response.Code)
	}
	wrongGroup := strings.Replace(android, `"group_id":"42"`, `"group_id":"43"`, 1)
	if response := request(router, "POST", "/push/token/register", wrongGroup, headers); response.Code != 403 {
		t.Fatalf("cross-group accepted: %d", response.Code)
	}
	if response := request(router, "POST", "/push/token/register", android, map[string]string{"x-token": "access", "X-PTT-Server": "https://evil.example"}); response.Code != 403 {
		t.Fatalf("server whitelist: %d", response.Code)
	}
	if response := request(router, "POST", "/push/token/unregister", fmt.Sprintf(`{"channel_uuid":%q}`, channelUUID), headers); response.Code != 200 || store.unregistered != 1 {
		t.Fatalf("unregister: %d", response.Code)
	}
}

func TestInternalAuthenticationAndOversizeBody(t *testing.T) {
	router, _, _ := testRouter(t, &memoryStore{}, nil)
	body := `{"speaker":"BG1AA","speaker_name":"Speaker","group_id":"42","user_id":"7"}`
	if response := request(router, "POST", "/internal/notify/speaking", body, nil); response.Code != 403 {
		t.Fatalf("missing internal key: %d", response.Code)
	}
	if response := request(router, "POST", "/internal/notify/speaking", body, map[string]string{"X-Internal-Key": "wrong"}); response.Code != 403 {
		t.Fatalf("wrong internal key: %d", response.Code)
	}
	oversize := `{"push_token":"` + strings.Repeat("a", 70*1024) + `"}`
	if response := request(router, "POST", "/push/token/register", oversize, map[string]string{"x-token": "access"}); response.Code != 400 {
		t.Fatalf("oversize body: %d", response.Code)
	}
	if response := request(router, "GET", "/health", "", nil); response.Code != 200 {
		t.Fatalf("health: %d", response.Code)
	}
}

func TestNotifyRoutesPlatformsExcludesSelfAndCleansOnlyInvalidTokens(t *testing.T) {
	tokenStore := &memoryStore{}
	invalid := &push.InvalidTokenError{Reason: "gone"}
	android := &fakeSender{platform: "android", failures: map[string]error{"bad": invalid, "temporary": errors.New("timeout")}}
	ios := &fakeSender{platform: "ios", failures: map[string]error{}}
	router, _, cfg := testRouter(t, tokenStore, nil)
	handler := NewHandler(tokenStore, map[string]push.Sender{"android": android, "ios": ios}, cfg)
	router = NewRouter(handler)
	tokenStore.tokens = []store.Token{
		{Value: "self", Platform: "android", UserID: "7", GroupID: "42"},
		{Value: "bad", Platform: "android", UserID: "8", GroupID: "42"},
		{Value: "temporary", Platform: "android", UserID: "9", GroupID: "42"},
		{Value: "good", Platform: "android", UserID: "10", GroupID: "42"},
		{Value: "ios-token", Platform: "ios", UserID: "11", GroupID: "42"},
	}
	response := request(router, "POST", "/internal/notify/speaking", `{"speaker":"BG1AA","speaker_name":"Speaker","dmrid":"46001","group_id":"42","group_name":"China","user_id":"7"}`, map[string]string{"X-Internal-Key": "internal"})
	if response.Code != 200 {
		t.Fatalf("notify: %d %s", response.Code, response.Body.String())
	}
	var result map[string]any
	_ = json.Unmarshal(response.Body.Bytes(), &result)
	if result["sent"] != float64(2) || result["failed"] != float64(2) {
		t.Fatalf("counts: %s", response.Body.String())
	}
	if len(android.payloads) != 3 || len(ios.payloads) != 1 {
		t.Fatalf("self exclusion: android=%d ios=%d", len(android.payloads), len(ios.payloads))
	}
	if android.payloads[0].SpeakerName != "Speaker" || ios.payloads[0].GroupID != "42" {
		t.Fatalf("payload mapping failed")
	}
	if len(tokenStore.removed) != 1 || tokenStore.removed[0] != "8:bad" {
		t.Fatalf("cleanup: %#v", tokenStore.removed)
	}
}

func TestRequestBodyIsLimitedBeforeJSONDecode(t *testing.T) {
	router, _, _ := testRouter(t, &memoryStore{}, nil)
	response := request(router, "POST", "/internal/notify/speaking", string(bytes.Repeat([]byte("x"), 65*1024)), map[string]string{"X-Internal-Key": "internal"})
	if response.Code != 400 {
		t.Fatalf("got %d", response.Code)
	}
}
