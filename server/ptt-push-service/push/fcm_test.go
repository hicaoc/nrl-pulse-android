package push

import (
	"context"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"ptt-push-service/config"
)

func TestFCMServiceAccountOAuthAndHighPriorityData(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	der, _ := x509.MarshalPKCS8PrivateKey(key)
	privatePEM := string(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der}))
	oauthCalls := 0
	var server *httptest.Server
	server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/token":
			oauthCalls++
			if err := r.ParseForm(); err != nil {
				t.Error(err)
			}
			parts := strings.Split(r.Form.Get("assertion"), ".")
			if len(parts) != 3 {
				t.Fatalf("invalid JWT")
			}
			signed, _ := base64.RawURLEncoding.DecodeString(parts[2])
			digest := sha256.Sum256([]byte(parts[0] + "." + parts[1]))
			if err := rsa.VerifyPKCS1v15(&key.PublicKey, crypto.SHA256, digest[:], signed); err != nil {
				t.Errorf("JWT signature: %v", err)
			}
			_ = json.NewEncoder(w).Encode(map[string]any{"access_token": "oauth-token", "expires_in": 3600})
		case "/messages":
			if r.Header.Get("Authorization") != "Bearer oauth-token" {
				t.Errorf("missing bearer token")
			}
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			message := body["message"].(map[string]any)
			if message["token"] != "fcm:token_not-hex" {
				t.Errorf("wrong token")
			}
			android := message["android"].(map[string]any)
			if android["priority"] != "HIGH" || android["ttl"] != "0s" {
				t.Errorf("wrong android options: %#v", android)
			}
			data := message["data"].(map[string]any)
			if data["speaker_name"] != "Speaker" || data["group_id"] != "42" {
				t.Errorf("wrong data: %#v", data)
			}
			_, _ = w.Write([]byte(`{"name":"projects/p/messages/1"}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer server.Close()
	credentials := []byte(fmt.Sprintf(`{"type":"service_account","client_email":"push@example.iam.gserviceaccount.com","private_key":%q,"private_key_id":"kid","token_uri":%q,"project_id":"project"}`, privatePEM, server.URL+"/token"))
	client, err := NewFCMClientWithHTTP(config.FCMConfig{Endpoint: server.URL + "/messages"}, credentials, server.Client())
	if err != nil {
		t.Fatal(err)
	}
	client.now = func() time.Time { return time.Unix(1000, 0) }
	payload := Payload{Speaker: "BG1AA", SpeakerName: "Speaker", GroupID: "42"}
	for i := 0; i < 2; i++ {
		if err := client.Send(context.Background(), "fcm:token_not-hex", payload); err != nil {
			t.Fatal(err)
		}
	}
	if oauthCalls != 1 {
		t.Fatalf("OAuth token was not cached: %d", oauthCalls)
	}
}

func TestFCMUnregisteredTokenIsClassifiedWithoutEchoingSecrets(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/token" {
			_, _ = w.Write([]byte(`{"access_token":"secret-access","expires_in":3600}`))
			return
		}
		w.WriteHeader(http.StatusNotFound)
		_, _ = w.Write([]byte(`{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}`))
	}))
	defer server.Close()
	key, _ := rsa.GenerateKey(rand.Reader, 2048)
	der, _ := x509.MarshalPKCS8PrivateKey(key)
	privatePEM := string(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der}))
	credentials := []byte(fmt.Sprintf(`{"type":"service_account","client_email":"a@example.com","private_key":%q,"private_key_id":"kid","token_uri":%q,"project_id":"project"}`, privatePEM, server.URL+"/token"))
	client, err := NewFCMClientWithHTTP(config.FCMConfig{Endpoint: server.URL + "/messages"}, credentials, server.Client())
	if err != nil {
		t.Fatal(err)
	}
	err = client.Send(context.Background(), "device-secret", Payload{})
	if !IsInvalidToken(err) {
		t.Fatalf("expected invalid token, got %v", err)
	}
	if strings.Contains(err.Error(), "device-secret") || strings.Contains(err.Error(), "secret-access") {
		t.Fatalf("secret leaked: %v", err)
	}
}

type concurrencySender struct {
	mu              sync.Mutex
	active, maximum int
}

func (s *concurrencySender) Platform() string { return "android" }
func (s *concurrencySender) Send(ctx context.Context, token string, payload Payload) error {
	s.mu.Lock()
	s.active++
	if s.active > s.maximum {
		s.maximum = s.active
	}
	s.mu.Unlock()
	time.Sleep(time.Millisecond)
	s.mu.Lock()
	s.active--
	s.mu.Unlock()
	return nil
}
func TestSendBatchBoundsConcurrency(t *testing.T) {
	sender := &concurrencySender{}
	tokens := make([]string, 100)
	errors := SendBatch(context.Background(), sender, tokens, Payload{})
	if sender.maximum > MaxPushConcurrency || sender.maximum == 0 {
		t.Fatalf("maximum concurrency %d", sender.maximum)
	}
	for _, err := range errors {
		if err != nil {
			t.Fatal(err)
		}
	}
}
