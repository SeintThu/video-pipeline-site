package com.douyin.pipeline.upload;

import java.nio.file.Path;

public interface TikTokContentPostingClient {
    String uploadVideo(Path videoFile, String accessToken, String privacyLevel) throws Exception;
}
