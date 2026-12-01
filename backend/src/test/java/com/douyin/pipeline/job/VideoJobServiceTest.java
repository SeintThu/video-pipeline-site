package com.douyin.pipeline.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.douyin.pipeline.config.RateLimiter;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(MockitoExtension.class)
class VideoJobServiceTest {
    @Mock
    private VideoJobRepository repository;

    @Mock
    private RateLimiter rateLimiter;

    private VideoJobService service;

    @BeforeEach
    void setUp() {
        service = new VideoJobService(repository, rateLimiter);
    }

    @Test
    void rejectsRequesterWhenRateLimitIsExceeded() {
        when(rateLimiter.tryAcquire("client")).thenReturn(false);

        assertThrows(RateLimitExceededException.class, () -> service.create("https://example.com/a", "client"));

        verify(repository, never()).findBySourceUrl(any());
        verify(repository, never()).save(any());
    }

    @Test
    void returnsExistingJobForDuplicateUrl() {
        VideoJob existing = new VideoJob("https://example.com/a");
        when(rateLimiter.tryAcquire("client")).thenReturn(true);
        when(repository.findBySourceUrl(existing.getSourceUrl())).thenReturn(Optional.of(existing));

        VideoJob result = service.create(existing.getSourceUrl(), "client");

        assertEquals(existing, result);
        verify(repository, never()).save(any());
    }

    @Test
    void createsJobForNewUrl() {
        when(rateLimiter.tryAcquire("client")).thenReturn(true);
        when(repository.findBySourceUrl("https://example.com/a")).thenReturn(Optional.empty());
        when(repository.save(any(VideoJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        VideoJob result = service.create("https://example.com/a", "client");

        assertEquals("PENDING", result.getStatus());
        assertEquals("https://example.com/a", result.getSourceUrl());
    }
}
