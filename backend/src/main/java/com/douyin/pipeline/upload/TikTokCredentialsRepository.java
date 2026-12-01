package com.douyin.pipeline.upload;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TikTokCredentialsRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public TikTokCredentialsRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public Optional<TikTokCredentials> findTikTokCredentials() {
        return jdbcTemplate.query("SELECT payload, expires_at FROM pipeline_credentials WHERE provider_key = ?",
                this::mapCredential, "tiktok_oauth").stream().findFirst();
    }

    private TikTokCredentials mapCredential(ResultSet resultSet, int row) throws SQLException {
        try {
            JsonNode payload = objectMapper.readTree(resultSet.getString("payload"));
            Timestamp expiresAt = resultSet.getTimestamp("expires_at");
            return new TikTokCredentials(
                    text(payload, "open_id"), text(payload, "access_token"), text(payload, "refresh_token"),
                    text(payload, "scope"), expiresAt == null ? null : expiresAt.toInstant());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not read TikTok OAuth credentials", exception);
        }
    }

    private static String text(JsonNode payload, String key) {
        JsonNode value = payload.get(key);
        return value == null || value.isNull() ? null : value.asText();
    }
}
