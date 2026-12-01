package com.douyin.pipeline.upload;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.springframework.stereotype.Component;

@Component
public class HttpTikTokContentPostingClient implements TikTokContentPostingClient {
    private final TikTokUploadProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpTikTokContentPostingClient(TikTokUploadProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
    }

    @Override
    public String uploadVideo(Path videoFile, String accessToken, String privacyLevel) throws Exception {
        long fileSize = Files.size(videoFile);
        if (fileSize <= 0) {
            throw new IllegalArgumentException("Video file is empty");
        }
        int chunkSize = Math.toIntExact(properties.chunkSizeBytes());
        int chunkCount = Math.toIntExact((fileSize + chunkSize - 1) / chunkSize);

        ObjectNode postInfo = objectMapper.createObjectNode()
                .put("privacy_level", privacyLevel);

        ObjectNode sourceInfo = objectMapper.createObjectNode()
                .put("source", "FILE_UPLOAD")
                .put("video_size", fileSize)
                .put("chunk_size", chunkSize)
                .put("total_chunk_count", chunkCount);

        String initBody = objectMapper.createObjectNode()
                .set("post_info", postInfo)
                .toString();

        // Attach source_info cleanly onto a typed ObjectNode
        ObjectNode root = objectMapper.createObjectNode();
        root.set("post_info", postInfo);
        root.set("source_info", sourceInfo);
        initBody = root.toString();

        HttpResponse<String> initResponse = send(HttpRequest.newBuilder(URI.create(properties.initUrl()))
                .timeout(properties.timeout())
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(initBody)).build());
        checkResponse(initResponse);
        JsonNode initJson = objectMapper.readTree(initResponse.body());
        String publishId = initJson.path("data").path("publish_id").asText();
        String uploadUrl = initJson.path("data").path("upload_url").asText(properties.uploadUrl());
        if (publishId.isBlank() || uploadUrl.isBlank()) {
            throw new IllegalStateException("TikTok upload initialization response omitted publish_id or upload_url");
        }

        try (var input = Files.newInputStream(videoFile)) {
            byte[] chunk = new byte[chunkSize];
            long offset = 0;
            int currentChunk;
            while ((currentChunk = readChunk(input, chunk)) > 0) {
                long end = offset + currentChunk - 1;
                HttpResponse<String> chunkResponse = send(HttpRequest.newBuilder(URI.create(uploadUrl))
                        .timeout(properties.timeout())
                        .header("Content-Type", "video/mp4")
                        .header("Content-Range", "bytes " + offset + "-" + end + "/" + fileSize)
                        .header("Content-Length", Integer.toString(currentChunk))
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(Arrays.copyOf(chunk, currentChunk)))
                        .build());
                checkResponse(chunkResponse);
                offset += currentChunk;
            }
        }
        return publishId;
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static void checkResponse(HttpResponse<String> response) {
        if (response.statusCode() == 401) {
            throw new TikTokUnauthorizedException("TikTok rejected the access token");
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("TikTok Content Posting API returned HTTP " + response.statusCode()
                    + ": " + response.body());
        }
    }

    private static int readChunk(java.io.InputStream input, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int read = input.read(buffer, offset, buffer.length - offset);
            if (read < 0) {
                break;
            }
            offset += read;
        }
        return offset;
    }
}