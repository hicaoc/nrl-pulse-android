package main

import (
	"context"
	"flag"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"ptt-push-service/config"
	"ptt-push-service/handler"
	"ptt-push-service/push"
	"ptt-push-service/store"
)

func main() {
	configPath := flag.String("config", "config.json", "配置文件路径")
	flag.Parse()
	cfg, err := config.Load(*configPath)
	if err != nil {
		log.Fatalf("加载配置失败: %v", err)
	}
	tokenStore, err := store.NewRedisStore(cfg.Redis.Addr, cfg.Redis.Password, cfg.Redis.DB)
	if err != nil {
		log.Fatalf("连接 Redis 失败: %v", err)
	}
	defer tokenStore.Close()
	senders := make(map[string]push.Sender)
	if cfg.APNs.KeyFile != "" {
		client, err := push.NewAPNsClient(cfg.APNs)
		if err != nil {
			log.Fatalf("初始化 APNs 失败: %v", err)
		}
		senders["ios"] = client
	}
	if cfg.FCM.CredentialsFile != "" {
		client, err := push.NewFCMClient(cfg.FCM)
		if err != nil {
			log.Fatalf("初始化 FCM 失败: %v", err)
		}
		senders["android"] = client
	}
	h := handler.NewHandler(tokenStore, senders, cfg)
	srv := &http.Server{Addr: cfg.Server.Addr, Handler: handler.NewRouter(h), ReadHeaderTimeout: 5 * time.Second, ReadTimeout: 10 * time.Second, WriteTimeout: 15 * time.Second, IdleTimeout: 60 * time.Second}
	go func() {
		log.Printf("PTT Push Service 启动: %s", cfg.Server.Addr)
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			log.Fatalf("服务启动失败: %v", err)
		}
	}()
	quit := make(chan os.Signal, 1)
	signal.Notify(quit, syscall.SIGINT, syscall.SIGTERM)
	<-quit
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_ = srv.Shutdown(ctx)
}
