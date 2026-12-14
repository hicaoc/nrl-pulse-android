package config

import (
	"encoding/json"
	"fmt"
	"os"
	"strings"
)

type Config struct {
	Server ServerConfig `json:"server"`
	Redis  RedisConfig  `json:"redis"`
	APNs   APNsConfig   `json:"apns"`
	FCM    FCMConfig    `json:"fcm"`
	Auth   AuthConfig   `json:"auth"`
}

type ServerConfig struct {
	Addr string `json:"addr"`
}
type RedisConfig struct {
	Addr     string `json:"addr"`
	Password string `json:"password"`
	DB       int    `json:"db"`
}
type APNsConfig struct {
	KeyFile    string `json:"key_file"`
	KeyID      string `json:"key_id"`
	TeamID     string `json:"team_id"`
	BundleID   string `json:"bundle_id"`
	Production bool   `json:"production"`
	Endpoint   string `json:"endpoint,omitempty"`
}
type FCMConfig struct {
	CredentialsFile string `json:"credentials_file"`
	ProjectID       string `json:"project_id"`
	Endpoint        string `json:"endpoint,omitempty"`
}
type AuthConfig struct {
	PTTServerURL   string   `json:"ptt_server_url"`
	AllowedServers []string `json:"allowed_servers"`
	InternalKey    string   `json:"internal_key"`
}

func Load(path string) (*Config, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("读取配置文件: %w", err)
	}
	var cfg Config
	if err := json.Unmarshal(data, &cfg); err != nil {
		return nil, fmt.Errorf("解析配置文件: %w", err)
	}
	if cfg.Server.Addr == "" {
		cfg.Server.Addr = ":8090"
	}
	if cfg.Redis.Addr == "" {
		cfg.Redis.Addr = "localhost:6379"
	}
	if cfg.APNs.BundleID == "" {
		cfg.APNs.BundleID = "com.pgarlic.pttapp.native"
	}
	if cfg.Auth.InternalKey == "" || cfg.Auth.InternalKey == "your-internal-secret-key-here" {
		return nil, fmt.Errorf("auth.internal_key 不能为空或使用示例占位符")
	}
	if strings.TrimSpace(cfg.Auth.PTTServerURL) == "" {
		return nil, fmt.Errorf("auth.ptt_server_url 不能为空")
	}
	if cfg.APNs.KeyFile == "" && cfg.FCM.CredentialsFile == "" {
		return nil, fmt.Errorf("至少需要配置 APNs 或 FCM")
	}
	return &cfg, nil
}
