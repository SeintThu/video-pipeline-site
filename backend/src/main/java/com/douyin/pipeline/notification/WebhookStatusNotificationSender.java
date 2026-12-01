package com.douyin.pipeline.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class WebhookStatusNotificationSender implements StatusNotificationSender {
    private final String webhookUrl;
    private final RestClient restClient;

    public WebhookStatusNotificationSender(
            @Value("${pipeline.notification.webhook-url:}") String webhookUrl,
            RestClient.Builder builder) {
        this.webhookUrl = webhookUrl;
        this.restClient = builder.build();
    }

    @Override
    public void send(StatusNotification notification) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            return;
        }
        restClient.post().uri(webhookUrl).body(notification).retrieve().toBodilessEntity();
    }
}
