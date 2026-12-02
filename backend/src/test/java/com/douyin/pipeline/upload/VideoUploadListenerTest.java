package com.douyin.pipeline.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.douyin.pipeline.job.VideoJob;
import com.douyin.pipeline.job.VideoJobRepository;
import com.douyin.pipeline.notification.StatusNotification;
import com.douyin.pipeline.notification.StatusNotificationSender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VideoUploadListenerTest {
    @Mock
    private VideoJobRepository repository;

    @Mock
    private TikTokPublisherService publisher;

    @Mock
    private StatusNotificationSender notificationSender;

    @TempDir
    Path storageDir;

    private VideoUploadListener listener;

    @BeforeEach
    void setUp() {
        listener = new VideoUploadListener(repository, publisher, notificationSender, new ObjectMapper(),
                storageDir.toString());
    }

    @Test
    void publishesVideoAndNotifiesChatOnSuccess() throws Exception {
        Path jobDirectory = Files.createDirectory(storageDir.resolve("42"));
        Path finalVideo = Files.write(jobDirectory.resolve("final.mp4"), new byte[] {1, 2, 3});
        VideoJob job = new VideoJob("https://example.com/video", "chat-1");
        when(repository.findById(42L)).thenReturn(Optional.of(job));
        when(publisher.publish(finalVideo)).thenReturn("publish-123");

        listener.consume(message("{\"jobId\":42}"));

        assertEquals("UPLOADED", job.getStatus());
        assertEquals("publish-123", job.getTiktokPublishId());
        verify(repository).save(job);
        verify(notificationSender).send(any(StatusNotification.class));
    }

    @Test
    void marksJobFailedAndNotifiesChatWhenPublisherErrors() throws Exception {
        Path jobDirectory = Files.createDirectory(storageDir.resolve("42"));
        Path finalVideo = Files.write(jobDirectory.resolve("final.mp4"), new byte[] {1});
        VideoJob job = new VideoJob("https://example.com/video", "chat-1");
        when(repository.findById(42L)).thenReturn(Optional.of(job));
        when(publisher.publish(finalVideo)).thenThrow(new IllegalStateException("TikTok rejected video"));

        listener.consume(message("{\"jobId\":42}"));

        assertEquals("FAILED", job.getStatus());
        assertEquals("TikTok rejected video", job.getErrorMessage());
        verify(repository).save(job);
        verify(notificationSender).send(any(StatusNotification.class));
    }

    @Test
    void rejectsMessageWhenFinalVideoIsMissing() throws Exception {
        VideoJob job = new VideoJob("https://example.com/video");
        when(repository.findById(42L)).thenReturn(Optional.of(job));

        listener.consume(message("{\"jobId\":42}"));

        verify(publisher, never()).publish(any());
        assertEquals("FAILED", job.getStatus());
        org.junit.jupiter.api.Assertions.assertTrue(job.getErrorMessage().contains("Final video not found"));
        verify(repository).save(job);
    }

    @Test
    void marksJobUploadingBeforePublishingAndFailedOnUploadError() throws Exception {
        Path jobDirectory = Files.createDirectory(storageDir.resolve("42"));
        Path finalVideo = Files.write(jobDirectory.resolve("final.mp4"), new byte[] {1});
        VideoJob job = new VideoJob("https://example.com/video", "chat-1");
        when(repository.findById(42L)).thenReturn(Optional.of(job));
        when(publisher.publish(finalVideo)).thenAnswer(invocation -> {
            assertEquals("UPLOADING", job.getStatus());
            throw new IllegalStateException("Upload failed");
        });

        listener.consume(message("{\"jobId\":42}"));

        assertEquals("FAILED", job.getStatus());
        assertEquals("Upload failed", job.getErrorMessage());
        verify(repository, org.mockito.Mockito.times(2)).save(job);
    }

    private static Message message(String body) {
        return new Message(body.getBytes(), new MessageProperties());
    }
}
