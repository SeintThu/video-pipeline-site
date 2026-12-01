package com.douyin.pipeline.upload;

import java.time.Instant;

public record TikTokCredentials(String openId, String accessToken, String refreshToken, String scope, Instant expiresAt) {
}
