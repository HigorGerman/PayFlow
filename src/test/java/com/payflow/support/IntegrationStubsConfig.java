package com.payflow.support;

import com.payflow.domain.exception.BusinessRuleException;
import com.payflow.integration.authorizer.TransferAuthorizer;
import com.payflow.integration.notifier.NotificationClient;
import com.payflow.messaging.TransferCompletedMessage;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

@TestConfiguration
public class IntegrationStubsConfig {

    @Bean
    @Primary
    public ControllableTransferAuthorizer controllableTransferAuthorizer() {
        return new ControllableTransferAuthorizer();
    }

    @Bean
    @Primary
    public RecordingRabbitTemplate recordingRabbitTemplate() {
        return new RecordingRabbitTemplate();
    }

    @Bean
    @Primary
    public RecordingNotificationClient recordingNotificationClient() {
        return new RecordingNotificationClient();
    }

    public static class ControllableTransferAuthorizer implements TransferAuthorizer {
        private final AtomicBoolean authorized = new AtomicBoolean(true);
        private volatile Consumer<UUID> hook;

        public void reset() {
            authorized.set(true);
            hook = null;
        }

        public void setAuthorized(boolean allow) {
            authorized.set(allow);
        }

        public void setHook(Consumer<UUID> hook) {
            this.hook = hook;
        }

        @Override
        public void authorize(UUID payerId, UUID payeeId, BigDecimal amount) {
            Consumer<UUID> currentHook = this.hook;
            if (currentHook != null) {
                currentHook.accept(payerId);
            }
            if (!authorized.get()) {
                throw new BusinessRuleException(
                        "TRANSFER_NOT_AUTHORIZED",
                        "Transferência não autorizada",
                        "A transferência não foi autorizada pelo serviço autorizador externo."
                );
            }
        }
    }

    public static class RecordingRabbitTemplate extends RabbitTemplate {
        private final List<TransferCompletedMessage> publishedMessages = new CopyOnWriteArrayList<>();
        private final AtomicBoolean simulateBrokerDown = new AtomicBoolean(false);

        public void reset() {
            publishedMessages.clear();
            simulateBrokerDown.set(false);
        }

        public void setSimulateBrokerDown(boolean down) {
            simulateBrokerDown.set(down);
        }

        public List<TransferCompletedMessage> getPublishedMessages() {
            return publishedMessages;
        }

        @Override
        public void afterPropertiesSet() {
            // No-op in offline unit/H2 tests
        }

        @Override
        public void convertAndSend(String exchange, String routingKey, Object object) throws AmqpException {
            recordOrFail(object);
        }

        @Override
        public void convertAndSend(String exchange,
                                   String routingKey,
                                   Object message,
                                   MessagePostProcessor messagePostProcessor) throws AmqpException {
            recordOrFail(message);
        }

        private void recordOrFail(Object object) {
            if (simulateBrokerDown.get()) {
                throw new AmqpConnectException(new ConnectException("Simulated RabbitMQ outage"));
            }
            if (object instanceof TransferCompletedMessage msg) {
                publishedMessages.add(msg);
            }
        }
    }

    public static class RecordingNotificationClient implements NotificationClient {
        private final List<TransferCompletedMessage> deliveredNotifications = new CopyOnWriteArrayList<>();

        public void reset() {
            deliveredNotifications.clear();
        }

        public List<TransferCompletedMessage> getDeliveredNotifications() {
            return deliveredNotifications;
        }

        @Override
        public void sendTransferReceivedNotification(TransferCompletedMessage message) {
            deliveredNotifications.add(message);
        }
    }
}
