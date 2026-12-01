package com.douyin.pipeline.upload;

import java.nio.file.Path;

public interface TikTokPublisher {
    String publish(Path videoFile) throws Exception;
}
