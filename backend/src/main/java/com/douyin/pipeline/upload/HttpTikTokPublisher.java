package com.douyin.pipeline.upload;

import java.nio.file.Path;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.RestClient;

@Component
public class HttpTikTokPublisher implements TikTokPublisher {
    private final TikTokProperties properties;
    private final RestClient restClient;

    public HttpTikTokPublisher(TikTokProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        this.restClient = builder.build();
    }

    @Override
    public String publish(Path videoFile) {
        if (properties.publishUrl() == null || properties.publishUrl().isBlank()) {
            throw new IllegalStateException("TIKTOK_PUBLISH_URL must be configured to publish videos");
        }
        if (properties.accessToken() == null || properties.accessToken().isBlank()) {
            throw new IllegalStateException("TIKTOK_ACCESS_TOKEN must be configured to publish videos");
        }
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part("video", new FileSystemResource(videoFile)).contentType(MediaType.APPLICATION_OCTET_STREAM);
        Map<?, ?> response = restClient.post()
                .uri(properties.publishUrl())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.accessToken())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body.build())
                .retrieve()
                .body(Map.class);
        Object publishId = response == null ? null : response.get("publish_id");
        if (publishId == null || publishId.toString().isBlank()) {
            throw new IllegalStateException("TikTok publisher response did not include publish_id");
        }
        return publishId.toString();
    }
}
