package com.douyin.pipeline.oauth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Service
public class TikTokOAuthService {
    private static final String PROVIDER_KEY = "tiktok_oauth";

    private final TikTokOAuthProperties properties;
    private final RestClient restClient;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public TikTokOAuthService(
            TikTokOAuthProperties properties,
            RestClient.Builder restClientBuilder,
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public TikTokTokenResponse exchangeCodeForTokens(String code) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_key", properties.clientKey());
        form.add("client_secret", properties.clientSecret());
        form.add("code", code);
        form.add("grant_type", "authorization_code");
        form.add("redirect_uri", properties.redirectUri());
        return requestAndStore(form);
    }

    public TikTokTokenResponse refreshAccessToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new TikTokOAuthException("A refresh_token is required to refresh TikTok credentials");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_key", properties.clientKey());
        form.add("client_secret", properties.clientSecret());
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        return requestAndStore(form);
    }

    private TikTokTokenResponse requestAndStore(MultiValueMap<String, String> form) {
        try {
            TikTokTokenResponse response = restClient.post()
                    .uri(properties.tokenUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TikTokTokenResponse.class);
            if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
                throw new TikTokOAuthException("TikTok token response is missing access_token");
            }
            store(response);
            return response;
        } catch (TikTokOAuthException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new TikTokOAuthException("TikTok OAuth token request failed: " + exception.getMessage(), exception);
        }
    }

    private void store(TikTokTokenResponse response) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("open_id", response.openId());
            payload.put("access_token", response.accessToken());
            payload.put("refresh_token", response.refreshToken());
            payload.put("scope", response.scope());
            String json = objectMapper.writeValueAsString(payload);
            Instant expiresAt = Instant.now().plusSeconds(response.expiresIn() == null ? 0 : response.expiresIn());
            jdbcTemplate.update("""
                    INSERT INTO pipeline_credentials (provider_key, payload, expires_at, updated_at)
                    VALUES (?, ?::jsonb, ?, CURRENT_TIMESTAMP)
                    ON CONFLICT (provider_key) DO UPDATE SET
                        payload = EXCLUDED.payload,
                        expires_at = EXCLUDED.expires_at,
                        updated_at = CURRENT_TIMESTAMP
                    """, PROVIDER_KEY, json, java.sql.Timestamp.from(expiresAt));
        } catch (JsonProcessingException exception) {
            throw new TikTokOAuthException("Could not serialize TikTok OAuth credentials", exception);
        }
    }
}
