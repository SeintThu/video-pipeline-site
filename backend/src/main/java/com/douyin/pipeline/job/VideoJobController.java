package com.douyin.pipeline.job;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/jobs")
public class VideoJobController {
    private final VideoJobService service;
    private final VideoJobRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final Path storageDir;

    public VideoJobController(
            VideoJobService service,
            VideoJobRepository repository,
            RabbitTemplate rabbitTemplate,
            @Value("${pipeline.storage-dir:./data/pipeline}") String storageDir) {
        this.service = service;
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.storageDir = Path.of(storageDir).toAbsolutePath().normalize();
    }

    @PostMapping
    public ResponseEntity<?> submit(
            @RequestBody(required = false) CreateVideoJobRequest request,
            @RequestHeader(name = "X-Requester-Key", required = false) String requesterKey) {
        if (request == null || request.sourceUrl() == null || request.sourceUrl().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "sourceUrl is required"));
        }
        String sourceUrl = request.sourceUrl().trim();
        if (!sourceUrl.startsWith("https://") && !sourceUrl.startsWith("http://")) {
            return ResponseEntity.badRequest().body(Map.of("error", "sourceUrl must be an HTTP or HTTPS URL"));
        }

        Optional<VideoJob> existing = repository.findBySourceUrl(sourceUrl);
        if (existing.isPresent()) {
            return ResponseEntity.ok(JobResponse.from(existing.get()));
        }

        String clientKey = requesterKey == null || requesterKey.isBlank() ? "unknown" : requesterKey.trim();
        VideoJob job;
        try {
            job = service.create(sourceUrl, clientKey, request.chatId());
        } catch (RateLimitExceededException exception) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", exception.getMessage()));
        }

        try {
            rabbitTemplate.convertAndSend("video.exchange", "video.download",
                    Map.of("jobId", job.getId(), "sourceUrl", job.getSourceUrl()));
        } catch (RuntimeException exception) {
            job.markFailed("Failed to enqueue video download: " + safeMessage(exception));
            repository.save(job);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", job.getErrorMessage(), "jobId", job.getId()));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(JobResponse.from(job));
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> submitUpload(
            @RequestParam("video") MultipartFile video,
            @RequestParam(name = "chatId", required = false) String chatId,
            @RequestHeader(name = "X-Requester-Key", required = false) String requesterKey) {
        if (video == null || video.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "video file is required"));
        }
        if (!isMp4(video)) {
            return ResponseEntity.badRequest().body(Map.of("error", "video must be a valid MP4 file"));
        }

        String uploadKey = "upload://" + UUID.randomUUID();
        String clientKey = requesterKey == null || requesterKey.isBlank() ? "unknown" : requesterKey.trim();
        VideoJob job;
        try {
            job = service.create(uploadKey, clientKey, chatId);
        } catch (RateLimitExceededException exception) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", exception.getMessage()));
        }

        Path jobDirectory = storageDir.resolve(job.getId().toString()).normalize();
        Path temporary = jobDirectory.resolve("raw.upload.mp4");
        Path destination = jobDirectory.resolve("raw.mp4");
        try {
            if (!jobDirectory.startsWith(storageDir)) {
                throw new IOException("Invalid job storage path");
            }
            Files.createDirectories(jobDirectory);
            video.transferTo(temporary);
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            job.markFailed("Failed to store uploaded video: " + safeMessage(exception));
            repository.save(job);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", job.getErrorMessage(), "jobId", job.getId()));
        }

        try {
            rabbitTemplate.convertAndSend("video.exchange", "video.edit",
                    Map.of("jobId", job.getId(), "sourceUrl", uploadKey));
        } catch (RuntimeException exception) {
            job.markFailed("Failed to enqueue video edit: " + safeMessage(exception));
            repository.save(job);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", job.getErrorMessage(), "jobId", job.getId()));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(JobResponse.from(job));
    }

    private static boolean isMp4(MultipartFile video) {
        try (var input = video.getInputStream()) {
            byte[] header = input.readNBytes(12);
            return header.length >= 8 && header[4] == 'f' && header[5] == 't'
                    && header[6] == 'y' && header[7] == 'p';
        } catch (IOException exception) {
            return false;
        }
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<?> getJob(@PathVariable Long jobId) {
        return repository.findById(jobId)
                .<ResponseEntity<?>>map(job -> ResponseEntity.ok(JobResponse.from(job)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    public record CreateVideoJobRequest(String sourceUrl, String chatId) { }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record JobResponse(Long jobId, String sourceUrl, String status, Instant createdAt,
                              String tiktokPublishId, String errorMessage) {
        static JobResponse from(VideoJob job) {
            return new JobResponse(job.getId(), job.getSourceUrl(), job.getStatus(), job.getCreatedAt(),
                    job.getTiktokPublishId(), job.getErrorMessage());
        }
    }
}
