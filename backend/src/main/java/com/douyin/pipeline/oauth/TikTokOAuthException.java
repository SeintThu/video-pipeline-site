package com.douyin.pipeline.oauth;

public class TikTokOAuthException extends RuntimeException {
    public TikTokOAuthException(String message) {
        super(message);
    }

    public TikTokOAuthException(String message, Throwable cause) {
        super(message, cause);
    }
}
