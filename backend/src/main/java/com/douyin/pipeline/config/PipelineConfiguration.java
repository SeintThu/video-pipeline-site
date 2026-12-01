package com.douyin.pipeline.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pipeline.rate-limit")
public record PipelineConfiguration(int capacity, Duration refillPeriod) {
}
