package com.douyin.pipeline.job;

import com.douyin.pipeline.config.RateLimiter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VideoJobService {
    private final VideoJobRepository repository;
    private final RateLimiter rateLimiter;

    public VideoJobService(VideoJobRepository repository, RateLimiter rateLimiter) {
        this.repository = repository;
        this.rateLimiter = rateLimiter;
    }

    @Transactional
    public VideoJob create(String sourceUrl, String requesterKey) {
        return create(sourceUrl, requesterKey, null);
    }

    @Transactional
    public VideoJob create(String sourceUrl, String requesterKey, String chatId) {
        if (!rateLimiter.tryAcquire(requesterKey)) {
            throw new RateLimitExceededException(requesterKey);
        }
        return repository.findBySourceUrl(sourceUrl).orElseGet(() -> repository.save(new VideoJob(sourceUrl, chatId)));
    }
}
