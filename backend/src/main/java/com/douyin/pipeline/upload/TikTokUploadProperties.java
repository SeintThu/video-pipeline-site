package com.douyin.pipeline.upload;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tiktok.upload")
public record TikTokUploadProperties(
        String baseUrl,
        String initUrl,
        String uploadUrl,
        String privacyLevel,
        long chunkSizeBytes,
        Duration timeout,
        Duration tokenRefreshBuffer) {
}
