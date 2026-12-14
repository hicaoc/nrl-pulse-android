package push

import (
	"context"
	"errors"
	"fmt"
	"sync"
)

const MaxPushConcurrency = 32

type InvalidTokenError struct{ Reason string }

func (e *InvalidTokenError) Error() string { return "invalid push token: " + e.Reason }
func IsInvalidToken(err error) bool        { var target *InvalidTokenError; return errors.As(err, &target) }

type Payload struct {
	Speaker     string
	SpeakerName string
	DmrID       string
	GroupID     string
	GroupName   string
}

type Sender interface {
	Platform() string
	Send(ctx context.Context, token string, payload Payload) error
}

func SendBatch(ctx context.Context, sender Sender, tokens []string, payload Payload) []error {
	results := make([]error, len(tokens))
	sem := make(chan struct{}, MaxPushConcurrency)
	var wg sync.WaitGroup
	for index, token := range tokens {
		wg.Add(1)
		go func(index int, token string) {
			defer wg.Done()
			select {
			case sem <- struct{}{}:
			case <-ctx.Done():
				results[index] = ctx.Err()
				return
			}
			defer func() { <-sem }()
			defer func() {
				if recovered := recover(); recovered != nil {
					results[index] = fmt.Errorf("push panic: %v", recovered)
				}
			}()
			results[index] = sender.Send(ctx, token, payload)
		}(index, token)
	}
	wg.Wait()
	return results
}
