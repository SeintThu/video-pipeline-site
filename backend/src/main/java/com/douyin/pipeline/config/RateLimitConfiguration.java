package com.douyin.pipeline.config;

import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
@EnableConfigurationProperties(PipelineConfiguration.class)
public class RateLimitConfiguration {
    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redisTemplate, PipelineConfiguration properties) {
        return new RedisRateLimiter(redisTemplate, properties.capacity(), properties.refillPeriod());
    }
}
