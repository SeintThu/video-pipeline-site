package com.douyin.pipeline.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.douyin.pipeline.oauth.TikTokOAuthService;
import com.douyin.pipeline.oauth.TikTokTokenResponse;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TikTokPublisherServiceTest {
    @Mock private TikTokCredentialsRepository credentialsRepository;
    @Mock private TikTokOAuthService oauthService;
    @Mock private TikTokContentPostingClient client;

    private TikTokPublisherService service;

    @BeforeEach
    void setUp() {
        service = new TikTokPublisherService(credentialsRepository, oauthService,
                new TikTokUploadProperties("https://open.tiktokapis.com", "init", "", "SELF_ONLY",
                        1024, Duration.ofSeconds(60), Duration.ofMinutes(5)), client);
    }

    @Test
    void loadsValidStoredTokenAndUploads() throws Exception {
        Path file = Path.of("final.mp4");
        when(credentialsRepository.findTikTokCredentials()).thenReturn(Optional.of(new TikTokCredentials(
                "open", "access", "refresh", "scope", Instant.now().plusSeconds(3600))));
        when(client.uploadVideo(file, "access", "SELF_ONLY")).thenReturn("publish-1");

        assertEquals("publish-1", service.publish(file));
        verify(oauthService, never()).refreshAccessToken(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void refreshesTokenBeforeUploadWhenNearExpiry() throws Exception {
        Path file = Path.of("final.mp4");
        when(credentialsRepository.findTikTokCredentials()).thenReturn(Optional.of(new TikTokCredentials(
                "open", "old-access", "refresh", "scope", Instant.now().plusSeconds(30))));
        when(oauthService.refreshAccessToken("refresh")).thenReturn(
                new TikTokTokenResponse("open", "new-access", "rotated-refresh", 3600L, null, "scope", "Bearer"));
        when(client.uploadVideo(file, "new-access", "SELF_ONLY")).thenReturn("publish-2");

        assertEquals("publish-2", service.publish(file));
        verify(client).uploadVideo(file, "new-access", "SELF_ONLY");
    }

    @Test
    void refreshesAndRetriesOnUnauthorizedUpload() throws Exception {
        Path file = Path.of("final.mp4");
        when(credentialsRepository.findTikTokCredentials()).thenReturn(Optional.of(new TikTokCredentials(
                "open", "old-access", "refresh", "scope", Instant.now().plusSeconds(3600))));
        when(oauthService.refreshAccessToken("refresh")).thenReturn(
                new TikTokTokenResponse("open", "new-access", "rotated-refresh", 3600L, null, "scope", "Bearer"));
        when(client.uploadVideo(file, "old-access", "SELF_ONLY")).thenThrow(new TikTokUnauthorizedException("401"));
        when(client.uploadVideo(file, "new-access", "SELF_ONLY")).thenReturn("publish-3");

        assertEquals("publish-3", service.publish(file));
        verify(client).uploadVideo(file, "new-access", "SELF_ONLY");
    }
}
