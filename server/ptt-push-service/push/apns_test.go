package push

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/x509"
	"encoding/json"
	"encoding/pem"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"ptt-push-service/config"
)

func TestAPNsPushToTalkContractAndInvalidToken(t *testing.T) {
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	der, err := x509.MarshalPKCS8PrivateKey(key)
	if err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(t.TempDir(), "AuthKey_TEST.p8")
	if err := os.WriteFile(path, pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der}), 0600); err != nil {
		t.Fatal(err)
	}
	deviceToken := strings.Repeat("ab", 32)
	status := http.StatusOK
	server := httptest.NewUnstartedServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/3/device/"+deviceToken {
			t.Errorf("path %s", r.URL.Path)
		}
		if r.Header.Get("apns-push-type") != "pushtotalk" || r.Header.Get("apns-topic") != "com.example.voip-ptt" || r.Header.Get("apns-priority") != "10" {
			t.Errorf("headers: %#v", r.Header)
		}
		if !strings.HasPrefix(r.Header.Get("authorization"), "bearer ") {
			t.Errorf("missing bearer")
		}
		var payload PTTPushPayload
		if err := json.NewDecoder(r.Body).Decode(&payload); err != nil {
			t.Error(err)
		}
		if payload.Speaker != "BG1AA" || payload.GroupID != "42" || payload.Aps == nil {
			t.Errorf("payload: %#v", payload)
		}
		w.Header().Set("apns-id", "test-id")
		w.WriteHeader(status)
		if status != http.StatusOK {
			_ = json.NewEncoder(w).Encode(map[string]string{"reason": "Unregistered"})
		}
	}))
	server.EnableHTTP2 = true
	server.StartTLS()
	defer server.Close()
	httpClient := server.Client()
	client, err := NewAPNsClientWithHTTP(config.APNsConfig{KeyFile: path, KeyID: "KEY", TeamID: "TEAM", BundleID: "com.example", Endpoint: server.URL}, httpClient)
	if err != nil {
		t.Fatal(err)
	}
	payload := Payload{Speaker: "BG1AA", GroupID: "42"}
	if err := client.Send(context.Background(), deviceToken, payload); err != nil {
		t.Fatal(err)
	}
	status = http.StatusGone
	if err := client.Send(context.Background(), deviceToken, payload); !IsInvalidToken(err) {
		t.Fatalf("expected invalid token, got %v", err)
	}
}
