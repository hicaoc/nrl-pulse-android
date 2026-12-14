package handler

import (
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"

	"ptt-push-service/config"
	"ptt-push-service/push"
	"ptt-push-service/store"

	"github.com/gin-gonic/gin"
)

var (
	hexTokenPattern    = regexp.MustCompile(`^[0-9a-fA-F]{32,256}$`)
	fcmTokenPattern    = regexp.MustCompile(`^[0-9A-Za-z_.:-]+$`)
	groupIDPattern     = regexp.MustCompile(`^[0-9A-Za-z_-]{1,64}$`)
	channelUUIDPattern = regexp.MustCompile(`^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$`)
)

type Handler struct {
	store      store.TokenStore
	senders    map[string]push.Sender
	cfg        *config.Config
	httpClient *http.Client
}

func NewHandler(store store.TokenStore, senders map[string]push.Sender, cfg *config.Config) *Handler {
	return &Handler{store: store, senders: senders, cfg: cfg, httpClient: &http.Client{Timeout: 5 * time.Second, CheckRedirect: func(req *http.Request, via []*http.Request) error { return http.ErrUseLastResponse }}}
}

func NewRouter(h *Handler) *gin.Engine {
	router := gin.New()
	router.Use(gin.Recovery())
	_ = router.SetTrustedProxies(nil)
	router.Use(func(c *gin.Context) {
		c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, 64*1024)
		c.Next()
	})
	pushGroup := router.Group("/push")
	pushGroup.Use(h.AuthMiddleware())
	pushGroup.POST("/token/register", h.RegisterToken)
	pushGroup.POST("/token/unregister", h.UnregisterToken)
	internal := router.Group("/internal")
	internal.Use(h.InternalAuthMiddleware())
	internal.POST("/notify/speaking", h.NotifySpeaking)
	router.GET("/health", func(c *gin.Context) { c.JSON(http.StatusOK, gin.H{"status": "ok"}) })
	return router
}

func serverNamespaceKey(serverURL string) string {
	normalized, err := normalizeServerURL(serverURL)
	if err != nil {
		normalized = strings.TrimRight(strings.ToLower(strings.TrimSpace(serverURL)), "/")
	}
	sum := sha256.Sum256([]byte(normalized))
	return hex.EncodeToString(sum[:8])
}

type RegisterTokenRequest struct {
	PushToken   string `json:"push_token" binding:"required"`
	ChannelUUID string `json:"channel_uuid" binding:"required"`
	GroupID     string `json:"group_id" binding:"required"`
	Platform    string `json:"platform"`
}
type UnregisterTokenRequest struct {
	ChannelUUID string `json:"channel_uuid" binding:"required"`
}
type NotifySpeakingRequest struct {
	Speaker     string `json:"speaker" binding:"required"`
	SpeakerName string `json:"speaker_name"`
	DmrID       string `json:"dmrid"`
	GroupID     string `json:"group_id" binding:"required"`
	GroupName   string `json:"group_name"`
	UserID      string `json:"user_id" binding:"required"`
}

func normalizePlatform(value string) string {
	switch strings.ToLower(strings.TrimSpace(value)) {
	case "", "ios", "apns":
		return "ios"
	case "android", "fcm":
		return "android"
	default:
		return ""
	}
}

func (h *Handler) RegisterToken(c *gin.Context) {
	var req RegisterTokenRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(400, gin.H{"code": 40000, "message": "参数错误"})
		return
	}
	userID, serverKey := c.GetString("user_id"), c.GetString("server_key")
	if userID == "" || serverKey == "" {
		c.JSON(401, gin.H{"code": 40100, "message": "未授权"})
		return
	}
	platform := normalizePlatform(req.Platform)
	validToken := (platform == "ios" && hexTokenPattern.MatchString(req.PushToken)) || (platform == "android" && len(req.PushToken) >= 32 && len(req.PushToken) <= 4096 && fcmTokenPattern.MatchString(req.PushToken))
	if platform == "" || !validToken || !groupIDPattern.MatchString(req.GroupID) || !channelUUIDPattern.MatchString(req.ChannelUUID) {
		c.JSON(400, gin.H{"code": 40000, "message": "无效的推送注册参数"})
		return
	}
	if currentGroup := c.GetString("current_group_id"); currentGroup != "" && currentGroup != req.GroupID {
		c.JSON(403, gin.H{"code": 40300, "message": "无权订阅非当前所在群组的推送"})
		return
	}
	token := store.Token{Value: req.PushToken, Platform: platform, UserID: userID, ChannelUUID: req.ChannelUUID, GroupID: req.GroupID}
	if err := h.store.RegisterToken(c, serverKey, userID, token); err != nil {
		log.Printf("注册 token 失败: user=%s err=%v", userID, err)
		c.JSON(500, gin.H{"code": 50000, "message": "注册失败"})
		return
	}
	c.JSON(200, gin.H{"code": 20000, "message": "ok"})
}

func (h *Handler) UnregisterToken(c *gin.Context) {
	var req UnregisterTokenRequest
	if err := c.ShouldBindJSON(&req); err != nil || !channelUUIDPattern.MatchString(req.ChannelUUID) {
		c.JSON(400, gin.H{"code": 40000, "message": "参数错误"})
		return
	}
	userID, serverKey := c.GetString("user_id"), c.GetString("server_key")
	if userID == "" || serverKey == "" {
		c.JSON(401, gin.H{"code": 40100, "message": "未授权"})
		return
	}
	if err := h.store.UnregisterToken(c, serverKey, userID); err != nil {
		c.JSON(500, gin.H{"code": 50000, "message": "注销失败"})
		return
	}
	c.JSON(200, gin.H{"code": 20000, "message": "ok"})
}

func (h *Handler) NotifySpeaking(c *gin.Context) {
	var req NotifySpeakingRequest
	if err := c.ShouldBindJSON(&req); err != nil || !groupIDPattern.MatchString(req.GroupID) || len(req.Speaker) > 128 || len(req.SpeakerName) > 256 {
		c.JSON(400, gin.H{"code": 40000, "message": "参数错误"})
		return
	}
	serverURL := h.cfg.Auth.PTTServerURL
	if clientServer := c.GetHeader("X-PTT-Server"); clientServer != "" {
		if !h.isAllowedServer(clientServer) {
			c.JSON(403, gin.H{"code": 40300, "message": "不允许的服务器地址"})
			return
		}
		serverURL = clientServer
	}
	serverKey := serverNamespaceKey(serverURL)
	tokens, err := h.store.GetGroupTokens(c, serverKey, req.GroupID, req.UserID)
	if err != nil {
		c.JSON(500, gin.H{"code": 50000, "message": "获取 token 失败"})
		return
	}
	payload := push.Payload{Speaker: req.Speaker, SpeakerName: req.SpeakerName, DmrID: req.DmrID, GroupID: req.GroupID, GroupName: req.GroupName}
	sent, failed := 0, 0
	for _, platform := range []string{"ios", "android"} {
		platformTokens := make([]store.Token, 0)
		values := make([]string, 0)
		for _, token := range tokens {
			if token.Platform == platform {
				platformTokens = append(platformTokens, token)
				values = append(values, token.Value)
			}
		}
		if len(values) == 0 {
			continue
		}
		sender := h.senders[platform]
		if sender == nil {
			failed += len(values)
			continue
		}
		results := push.SendBatch(c.Request.Context(), sender, values, payload)
		for index, err := range results {
			if err == nil {
				sent++
				continue
			}
			failed++
			if push.IsInvalidToken(err) {
				token := platformTokens[index]
				if err := h.store.RemoveToken(c, serverKey, token.UserID, token.Platform, token.Value); err != nil {
					log.Printf("清理失效 token 失败: user=%s err=%v", token.UserID, err)
				}
			}
		}
	}
	c.JSON(200, gin.H{"code": 20000, "message": "ok", "sent": sent, "failed": failed})
}

func (h *Handler) AuthMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		token := c.GetHeader("x-token")
		if token == "" {
			c.JSON(401, gin.H{"code": 40100, "message": "缺少 x-token"})
			c.Abort()
			return
		}
		serverURL := h.cfg.Auth.PTTServerURL
		if clientServer := c.GetHeader("X-PTT-Server"); clientServer != "" {
			if !h.isAllowedServer(clientServer) {
				c.JSON(403, gin.H{"code": 40300, "message": "不允许的服务器地址"})
				c.Abort()
				return
			}
			serverURL = clientServer
		}
		userID, groupID, err := h.verifyTokenAt(c, token, serverURL)
		if err != nil {
			c.JSON(401, gin.H{"code": 40100, "message": "token 验证失败"})
			c.Abort()
			return
		}
		c.Set("user_id", userID)
		c.Set("server_key", serverNamespaceKey(serverURL))
		c.Set("current_group_id", groupID)
		c.Next()
	}
}

func (h *Handler) InternalAuthMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		provided := sha256.Sum256([]byte(c.GetHeader("X-Internal-Key")))
		expected := sha256.Sum256([]byte(h.cfg.Auth.InternalKey))
		if c.GetHeader("X-Internal-Key") == "" || h.cfg.Auth.InternalKey == "" || subtle.ConstantTimeCompare(provided[:], expected[:]) != 1 {
			c.JSON(403, gin.H{"code": 40300, "message": "禁止访问"})
			c.Abort()
			return
		}
		c.Next()
	}
}

func normalizeServerURL(raw string) (string, error) {
	parsed, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || parsed.Host == "" || parsed.User != nil || parsed.RawQuery != "" || parsed.Fragment != "" || (parsed.Scheme != "https" && parsed.Scheme != "http") {
		return "", fmt.Errorf("invalid server URL")
	}
	parsed.Scheme = strings.ToLower(parsed.Scheme)
	parsed.Host = strings.ToLower(parsed.Host)
	return strings.TrimRight(parsed.String(), "/"), nil
}
func (h *Handler) isAllowedServer(serverURL string) bool {
	candidate, err := normalizeServerURL(serverURL)
	if err != nil {
		return false
	}
	if allowed, err := normalizeServerURL(h.cfg.Auth.PTTServerURL); err == nil && candidate == allowed {
		return true
	}
	for _, allowed := range h.cfg.Auth.AllowedServers {
		if normalized, err := normalizeServerURL(allowed); err == nil && candidate == normalized {
			return true
		}
	}
	return false
}

func (h *Handler) verifyTokenAt(c *gin.Context, xToken, serverURL string) (string, string, error) {
	normalized, err := normalizeServerURL(serverURL)
	if err != nil {
		return "", "", err
	}
	req, err := http.NewRequestWithContext(c.Request.Context(), http.MethodGet, normalized+"/user/info", nil)
	if err != nil {
		return "", "", err
	}
	req.Header.Set("x-token", xToken)
	resp, err := h.httpClient.Do(req)
	if err != nil {
		return "", "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return "", "", fmt.Errorf("PTT 服务端返回 %d", resp.StatusCode)
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if err != nil {
		return "", "", err
	}
	var result struct {
		Code int `json:"code"`
		Data struct {
			ID      int `json:"id"`
			GroupID int `json:"group_id"`
		} `json:"data"`
	}
	if err := json.Unmarshal(body, &result); err != nil || result.Code != 20000 || result.Data.ID <= 0 {
		return "", "", fmt.Errorf("token 无效")
	}
	group := ""
	if result.Data.GroupID > 0 {
		group = fmt.Sprintf("%d", result.Data.GroupID)
	}
	return fmt.Sprintf("%d", result.Data.ID), group, nil
}
