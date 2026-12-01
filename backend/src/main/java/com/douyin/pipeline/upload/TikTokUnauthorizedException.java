package com.douyin.pipeline.upload;

public class TikTokUnauthorizedException extends RuntimeException {
    public TikTokUnauthorizedException(String message) {
        super(message);
    }
}
