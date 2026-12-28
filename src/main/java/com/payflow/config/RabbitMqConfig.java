package com.payflow.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

    @Bean
    public TopicExchange transfersExchange(PayFlowProperties properties) {
        return new TopicExchange(properties.messaging().exchange(), true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange(PayFlowProperties properties) {
        return new DirectExchange(properties.messaging().dlx(), true, false);
    }

    @Bean
    public Queue transferCompletedQueue(PayFlowProperties properties) {
        return QueueBuilder.durable(properties.messaging().queue())
                .withArgument("x-dead-letter-exchange", properties.messaging().dlx())
                .withArgument("x-dead-letter-routing-key", properties.messaging().dlqRoutingKey())
                .build();
    }

    @Bean
    public Queue transferCompletedDlq(PayFlowProperties properties) {
        return QueueBuilder.durable(properties.messaging().dlq()).build();
    }

    @Bean
    public Binding transferCompletedBinding(Queue transferCompletedQueue,
                                            TopicExchange transfersExchange,
                                            PayFlowProperties properties) {
        return BindingBuilder.bind(transferCompletedQueue)
                .to(transfersExchange)
                .with(properties.messaging().routingKey());
    }

    @Bean
    public Binding transferCompletedDlqBinding(Queue transferCompletedDlq,
                                               DirectExchange deadLetterExchange,
                                               PayFlowProperties properties) {
        return BindingBuilder.bind(transferCompletedDlq)
                .to(deadLetterExchange)
                .with(properties.messaging().dlqRoutingKey());
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
