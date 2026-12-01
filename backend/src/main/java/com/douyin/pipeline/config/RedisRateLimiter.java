package com.douyin.pipeline.config;

import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

public class RedisRateLimiter implements RateLimiter {
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1]); "
                    + "if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; "
                    + "if count <= tonumber(ARGV[2]) then return 1 else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final int capacity;
    private final Duration refillPeriod;

    public RedisRateLimiter(StringRedisTemplate redisTemplate, int capacity, Duration refillPeriod) {
        if (capacity < 1 || refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("Rate limit capacity and period must be positive");
        }
        this.redisTemplate = redisTemplate;
        this.capacity = capacity;
        this.refillPeriod = refillPeriod;
    }

    @Override
    public boolean tryAcquire(String key) {
        Long result = redisTemplate.execute(SCRIPT, List.of("rate-limit:" + key),
                Long.toString(refillPeriod.toMillis()), Integer.toString(capacity));
        return Long.valueOf(1).equals(result);
    }
}
