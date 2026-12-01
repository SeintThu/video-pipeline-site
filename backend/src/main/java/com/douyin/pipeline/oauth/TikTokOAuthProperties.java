package com.douyin.pipeline.oauth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tiktok.oauth")
public record TikTokOAuthProperties(
        String clientKey, String clientSecret, String redirectUri, String tokenUrl, String authorizeUrl, String scopes) {
}
