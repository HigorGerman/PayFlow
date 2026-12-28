package com.payflow.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.config.PayFlowProperties;
import com.payflow.domain.entity.OutboxEvent;
import com.payflow.domain.enums.OutboxStatus;
import com.payflow.observability.CorrelationIdFilter;
import com.payflow.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OutboxPublisherService {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherService.class);
    private static final int MAX_OUTBOX_ATTEMPTS = 10;

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final PayFlowProperties properties;
    private final TransactionTemplate requiresNewTx;

    public OutboxPublisherService(OutboxEventRepository outboxEventRepository,
                                  RabbitTemplate rabbitTemplate,
                                  ObjectMapper objectMapper,
                                  PayFlowProperties properties,
                                  PlatformTransactionManager transactionManager) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOutboxCreated(OutboxCreatedApplicationEvent event) {
        publishSingleSafely(event.outboxEventId());
    }

    @Scheduled(fixedDelayString = "${payflow.outbox.poll-interval-ms:5000}")
    public void pollPendingOutboxEvents() {
        if (!properties.outbox().pollEnabled()) {
            return;
        }
        List<OutboxEvent> pending = outboxEventRepository.findByStatusOrderByCreatedAtAsc(
                OutboxStatus.PENDING,
                PageRequest.of(0, properties.outbox().batchSize())
        );
        for (OutboxEvent event : pending) {
            publishSingleSafely(event.getId());
        }
    }

    public void publishSingleSafely(UUID outboxId) {
        try {
            requiresNewTx.executeWithoutResult(status -> outboxEventRepository.findById(outboxId).ifPresent(outbox -> {
                if (outbox.getStatus() != OutboxStatus.PENDING) {
                    return;
                }
                try {
                    TransferCompletedMessage message = objectMapper.readValue(
                            outbox.getPayload(),
                            TransferCompletedMessage.class
                    );
                    String corrId = message.correlationId() != null
                            ? message.correlationId()
                            : CorrelationIdFilter.currentOrNewCorrelationId();

                    rabbitTemplate.convertAndSend(
                            properties.messaging().exchange(),
                            properties.messaging().routingKey(),
                            message,
                            amqpMessage -> {
                                amqpMessage.getMessageProperties()
                                        .setHeader(CorrelationIdFilter.CORRELATION_ID_HEADER, corrId);
                                return amqpMessage;
                            }
                    );
                    outbox.markPublished(Instant.now());
                    outboxEventRepository.save(outbox);
                    log.debug("Evento Outbox {} publicado no RabbitMQ com correlationId={}", outboxId, corrId);
                } catch (Exception ex) {
                    log.warn("Falha ao publicar evento Outbox {} no RabbitMQ (transferência preservada): {}",
                            outboxId, ex.getMessage());
                    outbox.recordFailure(ex.getMessage(), MAX_OUTBOX_ATTEMPTS);
                    outboxEventRepository.save(outbox);
                }
            }));
        } catch (Exception ex) {
            log.warn("Erro inesperado ao atualizar estado do Outbox {}: {}", outboxId, ex.getMessage());
        }
    }
}
