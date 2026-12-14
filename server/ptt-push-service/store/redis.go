package store

import (
	"context"
	"fmt"
	"time"

	"github.com/go-redis/redis/v8"
)

const tokenTTL = 24 * time.Hour

type Token struct {
	Value       string
	Platform    string
	UserID      string
	ChannelUUID string
	GroupID     string
}

type TokenStore interface {
	RegisterToken(ctx context.Context, serverKey, userID string, token Token) error
	UnregisterToken(ctx context.Context, serverKey, userID string) error
	RemoveToken(ctx context.Context, serverKey, userID, platform, pushToken string) error
	GetGroupTokens(ctx context.Context, serverKey, groupID, excludeUserID string) ([]Token, error)
	Close() error
}

type RedisStore struct{ client *redis.Client }

func NewRedisStore(addr, password string, db int) (*RedisStore, error) {
	client := redis.NewClient(&redis.Options{Addr: addr, Password: password, DB: db})
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	if err := client.Ping(ctx).Err(); err != nil {
		return nil, fmt.Errorf("Redis 连接失败: %w", err)
	}
	return &RedisStore{client: client}, nil
}

func tokenKey(serverKey, userID, platform string) string {
	return "push:token:" + serverKey + ":" + userID + ":" + platform
}
func channelKey(serverKey, userID, platform string) string {
	return "push:channel:" + serverKey + ":" + userID + ":" + platform
}
func userGroupKey(serverKey, userID string) string {
	return "push:user_group:" + serverKey + ":" + userID
}
func groupSetKey(serverKey, groupID string) string { return "push:group:" + serverKey + ":" + groupID }

func (s *RedisStore) RegisterToken(ctx context.Context, serverKey, userID string, token Token) error {
	oldGroupID, err := s.client.Get(ctx, userGroupKey(serverKey, userID)).Result()
	if err != nil && err != redis.Nil {
		return err
	}
	pipe := s.client.TxPipeline()
	if oldGroupID != "" && oldGroupID != token.GroupID {
		pipe.SRem(ctx, groupSetKey(serverKey, oldGroupID), userID)
	}
	pipe.Set(ctx, tokenKey(serverKey, userID, token.Platform), token.Value, tokenTTL)
	pipe.Set(ctx, channelKey(serverKey, userID, token.Platform), token.ChannelUUID, tokenTTL)
	pipe.Set(ctx, userGroupKey(serverKey, userID), token.GroupID, 0)
	pipe.SAdd(ctx, groupSetKey(serverKey, token.GroupID), userID)
	_, err = pipe.Exec(ctx)
	return err
}

func (s *RedisStore) UnregisterToken(ctx context.Context, serverKey, userID string) error {
	groupID, err := s.client.Get(ctx, userGroupKey(serverKey, userID)).Result()
	if err != nil && err != redis.Nil {
		return err
	}
	pipe := s.client.TxPipeline()
	for _, platform := range []string{"ios", "android"} {
		pipe.Del(ctx, tokenKey(serverKey, userID, platform), channelKey(serverKey, userID, platform))
	}
	pipe.Del(ctx, userGroupKey(serverKey, userID))
	if groupID != "" {
		pipe.SRem(ctx, groupSetKey(serverKey, groupID), userID)
	}
	_, err = pipe.Exec(ctx)
	return err
}

func (s *RedisStore) RemoveToken(ctx context.Context, serverKey, userID, platform, pushToken string) error {
	key := tokenKey(serverKey, userID, platform)
	current, err := s.client.Get(ctx, key).Result()
	if err == redis.Nil {
		return nil
	}
	if err != nil {
		return err
	}
	if current != pushToken {
		return nil
	}
	_, err = s.client.Del(ctx, key, channelKey(serverKey, userID, platform)).Result()
	return err
}

func (s *RedisStore) GetGroupTokens(ctx context.Context, serverKey, groupID, excludeUserID string) ([]Token, error) {
	members, err := s.client.SMembers(ctx, groupSetKey(serverKey, groupID)).Result()
	if err != nil {
		return nil, err
	}
	tokens := make([]Token, 0, len(members)*2)
	for _, userID := range members {
		if userID == excludeUserID {
			continue
		}
		valid := false
		for _, platform := range []string{"ios", "android"} {
			value, err := s.client.Get(ctx, tokenKey(serverKey, userID, platform)).Result()
			if err == redis.Nil {
				continue
			}
			if err != nil {
				return nil, err
			}
			channel, err := s.client.Get(ctx, channelKey(serverKey, userID, platform)).Result()
			if err != nil && err != redis.Nil {
				return nil, err
			}
			tokens = append(tokens, Token{Value: value, Platform: platform, UserID: userID, ChannelUUID: channel})
			valid = true
		}
		if !valid {
			if err := s.client.SRem(ctx, groupSetKey(serverKey, groupID), userID).Err(); err != nil {
				return nil, err
			}
		}
	}
	return tokens, nil
}

func (s *RedisStore) Close() error { return s.client.Close() }
