package com.douyin.pipeline.upload;

import com.douyin.pipeline.oauth.TikTokOAuthException;
import com.douyin.pipeline.oauth.TikTokOAuthService;
import com.douyin.pipeline.oauth.TikTokTokenResponse;
import java.nio.file.Path;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class TikTokPublisherService {
    private final TikTokCredentialsRepository credentialsRepository;
    private final TikTokOAuthService oauthService;
    private final TikTokUploadProperties properties;
    private final TikTokContentPostingClient client;

    public TikTokPublisherService(
            TikTokCredentialsRepository credentialsRepository,
            TikTokOAuthService oauthService,
            TikTokUploadProperties properties,
            TikTokContentPostingClient client) {
        this.credentialsRepository = credentialsRepository;
        this.oauthService = oauthService;
        this.properties = properties;
        this.client = client;
    }

    public String publish(Path videoFile) throws Exception {
        TikTokCredentials credentials = credentialsRepository.findTikTokCredentials()
                .orElseThrow(() -> new TikTokOAuthException("TikTok OAuth credentials are not configured"));
        credentials = refreshIfNeeded(credentials);
        try {
            return client.uploadVideo(videoFile, credentials.accessToken(), properties.privacyLevel());
        } catch (TikTokUnauthorizedException unauthorized) {
            if (credentials.refreshToken() == null || credentials.refreshToken().isBlank()) {
                throw new TikTokOAuthException("TikTok access token expired and no refresh token is available", unauthorized);
            }
            TikTokTokenResponse refreshed = oauthService.refreshAccessToken(credentials.refreshToken());
            return client.uploadVideo(videoFile, refreshed.accessToken(), properties.privacyLevel());
        }
    }

    private TikTokCredentials refreshIfNeeded(TikTokCredentials credentials) {
        Instant refreshBefore = Instant.now().plus(properties.tokenRefreshBuffer());
        if (credentials.expiresAt() != null && credentials.expiresAt().isAfter(refreshBefore)) {
            return credentials;
        }
        if (credentials.refreshToken() == null || credentials.refreshToken().isBlank()) {
            throw new TikTokOAuthException("TikTok access token is expired or expiring and no refresh token is available");
        }
        TikTokTokenResponse refreshed = oauthService.refreshAccessToken(credentials.refreshToken());
        return new TikTokCredentials(refreshed.openId(), refreshed.accessToken(), refreshed.refreshToken(),
                refreshed.scope(), Instant.now().plusSeconds(refreshed.expiresIn() == null ? 0 : refreshed.expiresIn()));
    }
}
