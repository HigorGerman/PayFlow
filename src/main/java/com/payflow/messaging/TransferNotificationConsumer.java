package com.payflow.messaging;

import com.payflow.integration.notifier.NotificationClient;
import com.payflow.observability.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class TransferNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransferNotificationConsumer.class);

    private final NotificationClient notificationClient;

    public TransferNotificationConsumer(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @RabbitListener(queues = "${payflow.messaging.queue}")
    public void handleTransferCompleted(
            TransferCompletedMessage message,
            @Header(name = CorrelationIdFilter.CORRELATION_ID_HEADER, required = false) String headerCorrelationId
    ) {
        String corrId = headerCorrelationId != null
                ? headerCorrelationId
                : (message.correlationId() != null ? message.correlationId() : "async-" + message.eventId());

        String previous = MDC.get(CorrelationIdFilter.MDC_KEY);
        MDC.put(CorrelationIdFilter.MDC_KEY, corrId);
        try {
            log.info("Processando notificação assíncrona de transferência transferId={} para payeeId={}",
                    message.transferId(), message.payeeId());
            notificationClient.sendTransferReceivedNotification(message);
        } finally {
            if (previous != null) {
                MDC.put(CorrelationIdFilter.MDC_KEY, previous);
            } else {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        }
    }
}
