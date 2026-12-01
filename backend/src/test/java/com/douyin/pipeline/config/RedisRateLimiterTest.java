package com.douyin.pipeline.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class RedisRateLimiterTest {
    @Test
    void admitsRequestsWithinLimit() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), eq("60000"), eq("2")))
                .thenReturn(1L);
        RedisRateLimiter limiter = new RedisRateLimiter(redis, 2, Duration.ofMinutes(1));

        assertTrue(limiter.tryAcquire("client"));
    }

    @Test
    void rejectsRequestsOverLimit() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), eq("60000"), eq("2")))
                .thenReturn(0L);
        RedisRateLimiter limiter = new RedisRateLimiter(redis, 2, Duration.ofMinutes(1));

        assertFalse(limiter.tryAcquire("client"));
    }
}
