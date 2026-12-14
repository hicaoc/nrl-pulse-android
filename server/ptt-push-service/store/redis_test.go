package store

import (
	"context"
	"testing"

	"github.com/alicebob/miniredis/v2"
)

func TestRedisStoreSeparatesPlatformServerAndGroup(t *testing.T) {
	redisServer := miniredis.RunT(t)
	store, err := NewRedisStore(redisServer.Addr(), "", 0)
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	ctx := context.Background()
	for _, item := range []struct{ server, user, group, token, platform string }{
		{"one", "speaker", "42", "a-token", "android"},
		{"one", "other", "42", "b-token", "android"},
		{"one", "other", "42", "ios-token", "ios"},
		{"two", "other", "42", "other-server", "android"},
		{"one", "third", "43", "c-token", "android"},
	} {
		if err := store.RegisterToken(ctx, item.server, item.user, Token{Value: item.token, Platform: item.platform, ChannelUUID: "channel-" + item.user, GroupID: item.group}); err != nil {
			t.Fatal(err)
		}
	}
	tokens, err := store.GetGroupTokens(ctx, "one", "42", "speaker")
	if err != nil {
		t.Fatal(err)
	}
	if len(tokens) != 2 {
		t.Fatalf("got %d tokens: %#v", len(tokens), tokens)
	}
	if tokens[0].UserID != "other" || tokens[1].UserID != "other" {
		t.Fatalf("self exclusion failed: %#v", tokens)
	}
}

func TestRedisStoreGroupSwitchUnregisterAndInvalidCleanup(t *testing.T) {
	redisServer := miniredis.RunT(t)
	store, _ := NewRedisStore(redisServer.Addr(), "", 0)
	defer store.Close()
	ctx := context.Background()
	if err := store.RegisterToken(ctx, "one", "u", Token{Value: "old", Platform: "android", ChannelUUID: "channel-u", GroupID: "1"}); err != nil {
		t.Fatal(err)
	}
	if err := store.RegisterToken(ctx, "one", "u", Token{Value: "new", Platform: "android", ChannelUUID: "channel-u", GroupID: "2"}); err != nil {
		t.Fatal(err)
	}
	old, _ := store.GetGroupTokens(ctx, "one", "1", "")
	if len(old) != 0 {
		t.Fatalf("old group retained: %#v", old)
	}
	if err := store.RemoveToken(ctx, "one", "u", "android", "stale-attempt"); err != nil {
		t.Fatal(err)
	}
	current, _ := store.GetGroupTokens(ctx, "one", "2", "")
	if len(current) != 1 || current[0].Value != "new" {
		t.Fatalf("new token removed: %#v", current)
	}
	if err := store.RemoveToken(ctx, "one", "u", "android", "new"); err != nil {
		t.Fatal(err)
	}
	current, _ = store.GetGroupTokens(ctx, "one", "2", "")
	if len(current) != 0 {
		t.Fatalf("invalid token retained: %#v", current)
	}
	if err := store.RegisterToken(ctx, "one", "u", Token{Value: "ios", Platform: "ios", ChannelUUID: "channel-u", GroupID: "2"}); err != nil {
		t.Fatal(err)
	}
	if err := store.RegisterToken(ctx, "one", "u", Token{Value: "android", Platform: "android", ChannelUUID: "channel-u", GroupID: "2"}); err != nil {
		t.Fatal(err)
	}
	if err := store.UnregisterToken(ctx, "one", "u"); err != nil {
		t.Fatal(err)
	}
	current, _ = store.GetGroupTokens(ctx, "one", "2", "")
	if len(current) != 0 {
		t.Fatalf("unregister retained tokens: %#v", current)
	}
}
