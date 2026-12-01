package com.douyin.pipeline.upload;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pipeline.tiktok")
public record TikTokProperties(String publishUrl, String accessToken, Duration timeout) {
}
