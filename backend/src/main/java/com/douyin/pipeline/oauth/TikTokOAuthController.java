package com.douyin.pipeline.oauth;

import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.web.util.UriComponentsBuilder;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TikTokOAuthController {
    private static final String SESSION_STATE = "tiktok_oauth_state";
    private final TikTokOAuthProperties properties;
    private final TikTokOAuthService oauthService;
    private final SecureRandom secureRandom = new SecureRandom();

    public TikTokOAuthController(TikTokOAuthService oauthService, TikTokOAuthProperties properties) {
        this.oauthService = oauthService;
        this.properties = properties;
    }

    @GetMapping("/api/oauth/tiktok/authorize")
    public ResponseEntity<Void> authorize(HttpSession session) {
        if (properties.clientKey() == null || properties.clientKey().isBlank()
                || properties.redirectUri() == null || properties.redirectUri().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        byte[] stateBytes = new byte[32];
        secureRandom.nextBytes(stateBytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(stateBytes);
        session.setAttribute(SESSION_STATE, state);
        String location = UriComponentsBuilder.fromUriString(properties.authorizeUrl())
                .queryParam("client_key", properties.clientKey())
                .queryParam("response_type", "code")
                .queryParam("scope", properties.scopes())
                .queryParam("redirect_uri", properties.redirectUri())
                .queryParam("state", state)
                .build().encode().toUriString();
        return ResponseEntity.status(HttpStatus.FOUND).header("Location", location).build();
    }

    @GetMapping("/api/oauth/tiktok/callback")
    public ResponseEntity<Map<String, String>> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription,
            HttpSession session) {
        Object expectedState = session.getAttribute(SESSION_STATE);
        session.removeAttribute(SESSION_STATE);
        if (!(expectedState instanceof String expected) || state == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.badRequest().body(Map.of(
                    "status", "error", "error", "invalid_state", "message", "TikTok OAuth state validation failed"));
        }
        if (error != null && !error.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "status", "error",
                    "error", error,
                    "message", errorDescription == null || errorDescription.isBlank()
                            ? "TikTok authorization was denied" : errorDescription));
        }
        if (code == null || code.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "status", "error", "error", "missing_code", "message", "TikTok callback did not include code"));
        }
        try {
            TikTokTokenResponse tokens = oauthService.exchangeCodeForTokens(code);
            return ResponseEntity.ok(Map.of("status", "connected", "open_id",
                    tokens.openId() == null ? "" : tokens.openId()));
        } catch (RuntimeException exception) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of(
                    "status", "error", "error", "token_exchange_failed",
                    "message", exception.getMessage() == null ? "TikTok token exchange failed" : exception.getMessage()));
        }
    }
}
