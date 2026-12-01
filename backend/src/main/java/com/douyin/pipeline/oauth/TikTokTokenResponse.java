package com.douyin.pipeline.oauth;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TikTokTokenResponse(
        @JsonProperty("open_id") String openId,
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") Long expiresIn,
        @JsonProperty("refresh_expires_in") Long refreshExpiresIn,
        String scope,
        @JsonProperty("token_type") String tokenType) {
}
