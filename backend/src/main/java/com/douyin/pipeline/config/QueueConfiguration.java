package com.douyin.pipeline.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class QueueConfiguration {
    public static final String VIDEO_EXCHANGE = "video.exchange";
    public static final String VIDEO_DLQ_EXCHANGE = "video.dlx";

    @Bean
    MessageConverter rabbitMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    DirectExchange videoExchange() {
        return new DirectExchange(VIDEO_EXCHANGE, true, false);
    }

    @Bean
    DirectExchange videoDeadLetterExchange() {
        return new DirectExchange(VIDEO_DLQ_EXCHANGE, true, false);
    }

    @Bean
    Queue downloadQueue() {
        return workQueue("video.download");
    }

    @Bean
    Queue editQueue() {
        return workQueue("video.edit");
    }

    @Bean
    Queue uploadQueue() {
        return workQueue("q.video.upload");
    }

    @Bean
    Queue downloadDeadLetterQueue() {
        return deadLetterQueue("video.download");
    }

    @Bean
    Queue editDeadLetterQueue() {
        return deadLetterQueue("video.edit");
    }

    @Bean
    Queue uploadDeadLetterQueue() {
        return deadLetterQueue("q.video.upload");
    }

    @Bean
    Binding downloadBinding(Queue downloadQueue, DirectExchange videoExchange) {
        return BindingBuilder.bind(downloadQueue).to(videoExchange).with("video.download");
    }

    @Bean
    Binding editBinding(Queue editQueue, DirectExchange videoExchange) {
        return BindingBuilder.bind(editQueue).to(videoExchange).with("video.edit");
    }

    @Bean
    Binding uploadBinding(Queue uploadQueue, DirectExchange videoExchange) {
        return BindingBuilder.bind(uploadQueue).to(videoExchange).with("q.video.upload");
    }

    @Bean
    Binding downloadDeadLetterBinding(Queue downloadDeadLetterQueue, DirectExchange videoDeadLetterExchange) {
        return BindingBuilder.bind(downloadDeadLetterQueue).to(videoDeadLetterExchange).with("video.download");
    }

    @Bean
    Binding editDeadLetterBinding(Queue editDeadLetterQueue, DirectExchange videoDeadLetterExchange) {
        return BindingBuilder.bind(editDeadLetterQueue).to(videoDeadLetterExchange).with("video.edit");
    }

    @Bean
    Binding uploadDeadLetterBinding(Queue uploadDeadLetterQueue, DirectExchange videoDeadLetterExchange) {
        return BindingBuilder.bind(uploadDeadLetterQueue).to(videoDeadLetterExchange).with("q.video.upload");
    }

    private Queue workQueue(String name) {
        return QueueBuilder.durable(name)
                .deadLetterExchange(VIDEO_DLQ_EXCHANGE)
                .deadLetterRoutingKey(name)
                .build();
    }

    private Queue deadLetterQueue(String name) {
        return QueueBuilder.durable(name + ".dlq").build();
    }
}
