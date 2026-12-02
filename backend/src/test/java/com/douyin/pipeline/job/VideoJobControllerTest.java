package com.douyin.pipeline.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class VideoJobControllerTest {
    @Mock private VideoJobService service;
    @Mock private VideoJobRepository repository;
    @Mock private RabbitTemplate rabbitTemplate;

    private VideoJobController controller;

    @BeforeEach
    void setUp(@TempDir Path storageDir) {
        controller = new VideoJobController(service, repository, rabbitTemplate, storageDir.toString());
    }

    @Test
    void createsJobAndDispatchesDownloadMessage() {
        when(repository.findBySourceUrl("https://www.douyin.com/video/123")).thenReturn(Optional.empty());
        VideoJob job = new VideoJob("https://www.douyin.com/video/123", "chat-1");
        ReflectionTestUtils.setField(job, "id", 12L);
        when(service.create(job.getSourceUrl(), "client-1", "chat-1")).thenReturn(job);

        ResponseEntity<?> response = controller.submit(
                new VideoJobController.CreateVideoJobRequest(job.getSourceUrl(), "chat-1"), "client-1");

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        verify(rabbitTemplate).convertAndSend(eq("video.exchange"), eq("video.download"), any(Object.class));
    }

    @Test
    void rejectsMissingOrInvalidUrl() {
        ResponseEntity<?> missing = controller.submit(null, "client");
        ResponseEntity<?> invalid = controller.submit(
                new VideoJobController.CreateVideoJobRequest("ftp://example.com/video", null), "client");

        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, invalid.getStatusCode());
        verify(service, never()).create(any(), any());
    }

    @Test
    void returnsExistingJobWithoutEnqueueingDuplicate() {
        VideoJob existing = new VideoJob("https://www.douyin.com/video/123");
        when(repository.findBySourceUrl(existing.getSourceUrl())).thenReturn(Optional.of(existing));

        ResponseEntity<?> response = controller.submit(
                new VideoJobController.CreateVideoJobRequest(existing.getSourceUrl(), null), "client");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(service, never()).create(any(), any(), any());
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    @Test
    void acceptsUploadedMp4AndDispatchesEditMessage() throws Exception {
        byte[] mp4 = new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
        MockMultipartFile file = new MockMultipartFile("video", "source.mp4", "video/mp4", mp4);
        VideoJob job = new VideoJob("upload://test", "chat-1");
        ReflectionTestUtils.setField(job, "id", 22L);
        when(service.create(any(String.class), eq("client-1"), eq("chat-1"))).thenReturn(job);

        ResponseEntity<?> response = controller.submitUpload(file, "chat-1", "client-1");

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        verify(rabbitTemplate).convertAndSend(eq("video.exchange"), eq("video.edit"), any(Object.class));
    }
}
