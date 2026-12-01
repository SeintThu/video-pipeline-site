package com.douyin.pipeline.job;

public class RateLimitExceededException extends RuntimeException {
    public RateLimitExceededException(String requesterKey) {
        super("Video job rate limit exceeded for requester: " + requesterKey);
    }
}
