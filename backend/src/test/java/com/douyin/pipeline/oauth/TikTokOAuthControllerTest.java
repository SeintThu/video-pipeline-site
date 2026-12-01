package com.douyin.pipeline.oauth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import jakarta.servlet.http.HttpSession;

@ExtendWith(MockitoExtension.class)
class TikTokOAuthControllerTest {
    @Mock
    private TikTokOAuthService service;

    @Mock
    private HttpSession session;

    private TikTokOAuthProperties properties = new TikTokOAuthProperties(
            "client-key", "client-secret", "https://app/callback", "https://open.tiktokapis.com/v2/oauth/token/",
            "https://www.tiktok.com/v2/auth/authorize/", "user.info.basic,video.publish");

    @Test
    void returnsCleanErrorForDeniedCallback() {
        TikTokOAuthController controller = new TikTokOAuthController(service, properties);
        org.mockito.Mockito.when(session.getAttribute("tiktok_oauth_state")).thenReturn("state-value");

        var response = controller.callback(null, "state-value", "access_denied", "User denied access", session);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("User denied access", response.getBody().get("message"));
        verify(service, never()).exchangeCodeForTokens(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void returnsCleanErrorForMissingCode() {
        TikTokOAuthController controller = new TikTokOAuthController(service, properties);

        var response = controller.callback(" ", null, null, null, session);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("invalid_state", response.getBody().get("error"));
    }

    @Test
    void rejectsCallbackWithMismatchedState() {
        TikTokOAuthController controller = new TikTokOAuthController(service, properties);
        org.mockito.Mockito.when(session.getAttribute("tiktok_oauth_state")).thenReturn("expected-state");

        var response = controller.callback("valid-code", "wrong-state", null, null, session);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("invalid_state", response.getBody().get("error"));
        verify(service, never()).exchangeCodeForTokens(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void exchangesValidCode() {
        TikTokOAuthController controller = new TikTokOAuthController(service, properties);
        org.mockito.Mockito.when(session.getAttribute("tiktok_oauth_state")).thenReturn("state-value");
        when(service.exchangeCodeForTokens("valid-code"))
                .thenReturn(new TikTokTokenResponse("open", "access", "refresh", 3600L, null, "scope", "Bearer"));

        var response = controller.callback("valid-code", "state-value", null, null, session);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("connected", response.getBody().get("status"));
        verify(service).exchangeCodeForTokens("valid-code");
    }

    @Test
    void authorizeRedirectsToTikTokAndStoresStateInSession() {
        TikTokOAuthController controller = new TikTokOAuthController(service, properties);

        var response = controller.authorize(session);

        assertEquals(HttpStatus.FOUND, response.getStatusCode());
        org.mockito.ArgumentCaptor<String> state = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(session).setAttribute(org.mockito.ArgumentMatchers.eq("tiktok_oauth_state"), state.capture());
        org.junit.jupiter.api.Assertions.assertTrue(response.getHeaders().getLocation().toString()
                .contains("state=" + state.getValue()));
    }
}
