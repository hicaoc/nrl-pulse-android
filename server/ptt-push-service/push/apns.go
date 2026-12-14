package push

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"time"

	"ptt-push-service/config"

	"github.com/sideshow/apns2"
	"github.com/sideshow/apns2/token"
)

type APNsClient struct {
	client   *apns2.Client
	bundleID string
}

type PTTPushPayload struct {
	Aps         map[string]interface{} `json:"aps"`
	Speaker     string                 `json:"speaker"`
	SpeakerName string                 `json:"speakerName"`
	DmrID       string                 `json:"dmrid,omitempty"`
	GroupID     string                 `json:"groupId"`
	GroupName   string                 `json:"groupName,omitempty"`
}

func NewAPNsClient(cfg config.APNsConfig) (*APNsClient, error) {
	return NewAPNsClientWithHTTP(cfg, &http.Client{Timeout: 10 * time.Second, CheckRedirect: noRedirect})
}

func NewAPNsClientWithHTTP(cfg config.APNsConfig, httpClient *http.Client) (*APNsClient, error) {
	authKey, err := token.AuthKeyFromFile(cfg.KeyFile)
	if err != nil {
		return nil, fmt.Errorf("加载 APNs 私钥: %w", err)
	}
	authToken := &token.Token{AuthKey: authKey, KeyID: cfg.KeyID, TeamID: cfg.TeamID}
	client := apns2.NewTokenClient(authToken)
	client.HTTPClient = httpClient
	if cfg.Production {
		client.Production()
	} else {
		client.Development()
	}
	if cfg.Endpoint != "" {
		client.Host = cfg.Endpoint
	}
	return &APNsClient{client: client, bundleID: cfg.BundleID}, nil
}

func (c *APNsClient) Platform() string { return "ios" }

func (c *APNsClient) Send(ctx context.Context, deviceToken string, payload Payload) error {
	payloadBytes, err := json.Marshal(PTTPushPayload{Aps: map[string]interface{}{}, Speaker: payload.Speaker, SpeakerName: payload.SpeakerName, DmrID: payload.DmrID, GroupID: payload.GroupID, GroupName: payload.GroupName})
	if err != nil {
		return err
	}
	notification := &apns2.Notification{DeviceToken: deviceToken, Topic: c.bundleID + ".voip-ptt", Payload: payloadBytes,
		Priority: apns2.PriorityHigh, Expiration: time.Time{}, PushType: "pushtotalk"}
	if err := ctx.Err(); err != nil {
		return err
	}
	resp, err := c.client.Push(notification)
	if err != nil {
		return fmt.Errorf("发送 APNs 推送: %w", err)
	}
	if resp.Sent() {
		return nil
	}
	if resp.Reason == apns2.ReasonUnregistered || resp.Reason == apns2.ReasonBadDeviceToken || resp.StatusCode == http.StatusGone {
		return &InvalidTokenError{Reason: "APNs " + resp.Reason}
	}
	return fmt.Errorf("APNs 推送失败: %d %s", resp.StatusCode, resp.Reason)
}
