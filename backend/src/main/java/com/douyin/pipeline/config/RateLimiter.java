package com.douyin.pipeline.config;

public interface RateLimiter {
    boolean tryAcquire(String key);
}
