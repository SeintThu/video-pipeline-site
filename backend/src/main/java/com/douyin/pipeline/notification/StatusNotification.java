package com.douyin.pipeline.notification;

public record StatusNotification(String chatId, Long jobId, String status, String message) {
}
