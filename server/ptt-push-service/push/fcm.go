package push

import (
	"bytes"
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
	"io"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"

	"ptt-push-service/config"
)

type serviceAccount struct {
	ClientEmail  string `json:"client_email"`
	PrivateKey   string `json:"private_key"`
	PrivateKeyID string `json:"private_key_id"`
	TokenURI     string `json:"token_uri"`
	ProjectID    string `json:"project_id"`
	Type         string `json:"type"`
}

type FCMClient struct {
	credentials serviceAccount
	privateKey  *rsa.PrivateKey
	projectID   string
	endpoint    string
	httpClient  *http.Client
	mu          sync.Mutex
	accessToken string
	expiresAt   time.Time
	now         func() time.Time
}

func NewFCMClient(cfg config.FCMConfig) (*FCMClient, error) {
	data, err := os.ReadFile(cfg.CredentialsFile)
	if err != nil {
		return nil, fmt.Errorf("读取 FCM 服务账号: %w", err)
	}
	return NewFCMClientWithHTTP(cfg, data, &http.Client{Timeout: 10 * time.Second, CheckRedirect: noRedirect})
}

func NewFCMClientWithHTTP(cfg config.FCMConfig, data []byte, client *http.Client) (*FCMClient, error) {
	if len(data) > 1024*1024 {
		return nil, fmt.Errorf("FCM 服务账号文件过大")
	}
	var credentials serviceAccount
	if err := json.Unmarshal(data, &credentials); err != nil {
		return nil, fmt.Errorf("解析 FCM 服务账号: %w", err)
	}
	if credentials.Type != "service_account" || credentials.ClientEmail == "" || credentials.TokenURI == "" || credentials.PrivateKeyID == "" {
		return nil, fmt.Errorf("FCM 服务账号字段不完整")
	}
	block, _ := pem.Decode([]byte(credentials.PrivateKey))
	if block == nil {
		return nil, fmt.Errorf("FCM 私钥 PEM 无效")
	}
	parsed, err := x509.ParsePKCS8PrivateKey(block.Bytes)
	if err != nil {
		return nil, fmt.Errorf("FCM 私钥无效: %w", err)
	}
	key, ok := parsed.(*rsa.PrivateKey)
	if !ok {
		return nil, fmt.Errorf("FCM 私钥不是 RSA")
	}
	project := cfg.ProjectID
	if project == "" {
		project = credentials.ProjectID
	}
	if project == "" {
		return nil, fmt.Errorf("FCM project_id 不能为空")
	}
	endpoint := cfg.Endpoint
	if endpoint == "" {
		endpoint = "https://fcm.googleapis.com/v1/projects/" + url.PathEscape(project) + "/messages:send"
	}
	if client == nil {
		client = &http.Client{Timeout: 10 * time.Second, CheckRedirect: noRedirect}
	}
	return &FCMClient{credentials: credentials, privateKey: key, projectID: project, endpoint: endpoint, httpClient: client, now: time.Now}, nil
}

func noRedirect(req *http.Request, via []*http.Request) error { return http.ErrUseLastResponse }
func (c *FCMClient) Platform() string                         { return "android" }

func (c *FCMClient) token(ctx context.Context) (string, error) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.accessToken != "" && c.now().Before(c.expiresAt) {
		return c.accessToken, nil
	}
	header, _ := json.Marshal(map[string]string{"alg": "RS256", "typ": "JWT", "kid": c.credentials.PrivateKeyID})
	now := c.now()
	claims, _ := json.Marshal(map[string]any{"iss": c.credentials.ClientEmail, "scope": "https://www.googleapis.com/auth/firebase.messaging", "aud": c.credentials.TokenURI, "iat": now.Unix(), "exp": now.Add(time.Hour).Unix()})
	unsigned := base64.RawURLEncoding.EncodeToString(header) + "." + base64.RawURLEncoding.EncodeToString(claims)
	digest := sha256.Sum256([]byte(unsigned))
	signature, err := rsa.SignPKCS1v15(rand.Reader, c.privateKey, crypto.SHA256, digest[:])
	if err != nil {
		return "", err
	}
	assertion := unsigned + "." + base64.RawURLEncoding.EncodeToString(signature)
	form := url.Values{"grant_type": {"urn:ietf:params:oauth:grant-type:jwt-bearer"}, "assertion": {assertion}}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, c.credentials.TokenURI, strings.NewReader(form.Encode()))
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return "", fmt.Errorf("FCM OAuth 请求失败: %w", err)
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if err != nil {
		return "", err
	}
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("FCM OAuth 返回 %d", resp.StatusCode)
	}
	var token struct {
		AccessToken string `json:"access_token"`
		ExpiresIn   int64  `json:"expires_in"`
	}
	if err := json.Unmarshal(body, &token); err != nil || token.AccessToken == "" {
		return "", fmt.Errorf("FCM OAuth 响应无效")
	}
	c.accessToken = token.AccessToken
	c.expiresAt = now.Add(time.Duration(token.ExpiresIn)*time.Second - time.Minute)
	return c.accessToken, nil
}

func (c *FCMClient) Send(ctx context.Context, token string, payload Payload) error {
	accessToken, err := c.token(ctx)
	if err != nil {
		return err
	}
	message := map[string]any{"message": map[string]any{
		"token":   token,
		"android": map[string]any{"priority": "HIGH", "ttl": "0s"},
		"data":    map[string]string{"speaker": payload.Speaker, "speaker_name": payload.SpeakerName, "dmrid": payload.DmrID, "group_id": payload.GroupID, "group_name": payload.GroupName},
	}}
	encoded, _ := json.Marshal(message)
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, c.endpoint, bytes.NewReader(encoded))
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+accessToken)
	req.Header.Set("Content-Type", "application/json")
	resp, err := c.httpClient.Do(req)
	if err != nil {
		return fmt.Errorf("FCM 请求失败: %w", err)
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if err != nil {
		return err
	}
	if resp.StatusCode >= 200 && resp.StatusCode < 300 {
		return nil
	}
	if resp.StatusCode == http.StatusUnauthorized {
		c.mu.Lock()
		c.accessToken = ""
		c.expiresAt = time.Time{}
		c.mu.Unlock()
	}
	var result struct {
		Error struct {
			Status  string `json:"status"`
			Message string `json:"message"`
			Details []struct {
				ErrorCode string `json:"errorCode"`
			} `json:"details"`
		} `json:"error"`
	}
	_ = json.Unmarshal(body, &result)
	invalid := resp.StatusCode == http.StatusNotFound || result.Error.Status == "NOT_FOUND"
	for _, detail := range result.Error.Details {
		if detail.ErrorCode == "UNREGISTERED" {
			invalid = true
		}
	}
	if result.Error.Status == "INVALID_ARGUMENT" && strings.Contains(strings.ToLower(result.Error.Message), "registration token") {
		invalid = true
	}
	if invalid {
		return &InvalidTokenError{Reason: "FCM " + strconv.Itoa(resp.StatusCode)}
	}
	return fmt.Errorf("FCM 推送失败: %d %s", resp.StatusCode, result.Error.Status)
}
