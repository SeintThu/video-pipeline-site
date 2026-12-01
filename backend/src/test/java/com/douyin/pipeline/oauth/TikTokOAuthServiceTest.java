package com.douyin.pipeline.oauth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class TikTokOAuthServiceTest {
    @Mock
    private JdbcTemplate jdbcTemplate;

    private MockRestServiceServer server;
    private TikTokOAuthService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new TikTokOAuthService(
                new TikTokOAuthProperties("client-key", "client-secret", "https://app/callback",
                        "https://open.tiktokapis.com/v2/oauth/token/", "https://www.tiktok.com/v2/auth/authorize/",
                        "user.info.basic,video.publish"),
                builder, jdbcTemplate, new ObjectMapper());
    }

    @Test
    void exchangesAuthorizationCodeAndStoresCredentials() {
        server.expect(requestTo("https://open.tiktokapis.com/v2/oauth/token/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=authorization_code")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("code=auth-code")))
                .andRespond(withSuccess("""
                        {"open_id":"open-1","access_token":"access-1","refresh_token":"refresh-1","scope":"user.info.basic","expires_in":3600}
                        """, MediaType.APPLICATION_JSON));

        TikTokTokenResponse response = service.exchangeCodeForTokens("auth-code");

        assertEquals("access-1", response.accessToken());
        verify(jdbcTemplate).update(any(String.class), eq("tiktok_oauth"),
                org.mockito.ArgumentMatchers.contains("\"refresh_token\":\"refresh-1\""), any(Timestamp.class));
        server.verify();
    }

    @Test
    void refreshStoresRotatedRefreshToken() {
        server.expect(requestTo("https://open.tiktokapis.com/v2/oauth/token/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=refresh_token")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("refresh_token=old-refresh")))
                .andRespond(withSuccess("""
                        {"open_id":"open-1","access_token":"access-2","refresh_token":"rotated-refresh","scope":"video.publish","expires_in":7200}
                        """, MediaType.APPLICATION_JSON));

        TikTokTokenResponse response = service.refreshAccessToken("old-refresh");

        assertEquals("rotated-refresh", response.refreshToken());
        verify(jdbcTemplate).update(any(String.class), eq("tiktok_oauth"),
                org.mockito.ArgumentMatchers.contains("\"refresh_token\":\"rotated-refresh\""), any(Timestamp.class));
        server.verify();
    }

    @Test
    void rejectsResponseMissingAccessToken() {
        server.expect(requestTo("https://open.tiktokapis.com/v2/oauth/token/"))
                .andRespond(withSuccess("{\"open_id\":\"open-1\"}", MediaType.APPLICATION_JSON));

        TikTokOAuthException exception = assertThrows(TikTokOAuthException.class,
                () -> service.exchangeCodeForTokens("auth-code"));

        assertEquals("TikTok token response is missing access_token", exception.getMessage());
    }
}
