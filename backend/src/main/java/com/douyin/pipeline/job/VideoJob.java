package com.douyin.pipeline.job;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "video_job")
public class VideoJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 2048)
    private String sourceUrl;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(length = 256)
    private String chatId;

    @Column(length = 256)
    private String tiktokPublishId;

    @Column(length = 2000)
    private String errorMessage;

    protected VideoJob() {
    }

    public VideoJob(String sourceUrl) {
        this(sourceUrl, null);
    }

    public VideoJob(String sourceUrl, String chatId) {
        this.sourceUrl = sourceUrl;
        this.status = "PENDING";
        this.createdAt = Instant.now();
        this.chatId = chatId;
    }

    public Long getId() {
        return id;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getChatId() {
        return chatId;
    }

    public String getTiktokPublishId() {
        return tiktokPublishId;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void markPublished(String publishId) {
        this.status = "PUBLISHED";
        this.tiktokPublishId = publishId;
        this.errorMessage = null;
    }

    public void markUploaded(String publishId) {
        this.status = "UPLOADED";
        this.tiktokPublishId = publishId;
        this.errorMessage = null;
    }

    public void markUploading() {
        this.status = "UPLOADING";
        this.errorMessage = null;
    }

    public void markFailed(String message) {
        this.status = "FAILED";
        this.errorMessage = message;
    }
}
