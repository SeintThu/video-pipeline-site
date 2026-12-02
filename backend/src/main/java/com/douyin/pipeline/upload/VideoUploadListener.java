package com.douyin.pipeline.upload;

import com.douyin.pipeline.job.VideoJob;
import com.douyin.pipeline.job.VideoJobRepository;
import com.douyin.pipeline.notification.StatusNotification;
import com.douyin.pipeline.notification.StatusNotificationSender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class VideoUploadListener {
    private final VideoJobRepository repository;
    private final TikTokPublisherService publisher;
    private final StatusNotificationSender notificationSender;
    private final ObjectMapper objectMapper;
    private final Path storageDir;

    public VideoUploadListener(
            VideoJobRepository repository,
            TikTokPublisherService publisher,
            StatusNotificationSender notificationSender,
            ObjectMapper objectMapper,
            @Value("${pipeline.storage-dir:/data/pipeline}") String storageDir) {
        this.repository = repository;
        this.publisher = publisher;
        this.notificationSender = notificationSender;
        this.objectMapper = objectMapper;
        this.storageDir = Path.of(storageDir).toAbsolutePath().normalize();
    }

    @RabbitListener(queues = "q.video.upload")
    @Transactional
    public void consume(Message amqpMessage) throws Exception {
        byte[] body = amqpMessage.getBody();
        Map<String, Object> message = objectMapper.readValue(body,
                objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
        Object rawId = message.get("jobId");
        if (rawId == null || rawId.toString().isBlank()) {
            throw new IllegalArgumentException("Upload message must include jobId");
        }
        Long jobId;
        try {
            jobId = Long.valueOf(rawId.toString());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("jobId must be a numeric VideoJob id", exception);
        }
        VideoJob job = repository.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("VideoJob not found: " + jobId));
        Path jobDirectory = storageDir.resolve(jobId.toString()).normalize();
        if (!jobDirectory.startsWith(storageDir)) {
            throw new IllegalArgumentException("Invalid jobId storage path");
        }
        Path videoFile = jobDirectory.resolve("final.mp4");
        try {
            if (!Files.isRegularFile(videoFile)) {
                throw new IllegalStateException("Final video not found: " + videoFile);
            }
            job.markUploading();
            repository.save(job);
            String publishId = publisher.publish(videoFile);
            job.markUploaded(publishId);
            repository.save(job);
            notificationSender.send(new StatusNotification(job.getChatId(), jobId, job.getStatus(),
                    "Video uploaded to TikTok drafts (" + publishId + "). Open TikTok inbox to review and publish it."));
        } catch (Exception exception) {
            job.markFailed(safeMessage(exception));
            repository.save(job);
            notificationSender.send(new StatusNotification(job.getChatId(), jobId, job.getStatus(), job.getErrorMessage()));
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        }
        return message.length() <= 2000 ? message : message.substring(0, 2000);
    }
}
