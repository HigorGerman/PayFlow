package com.payflow.integration.notifier;

import com.payflow.messaging.TransferCompletedMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class HttpNotificationClient implements NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(HttpNotificationClient.class);

    private final RestClient restClient;

    public HttpNotificationClient(@Qualifier("notifierRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public void sendTransferReceivedNotification(TransferCompletedMessage message) {
        Map<String, Object> payload = Map.of(
                "transferId", message.transferId(),
                "email", message.payeeEmail(),
                "payeeName", message.payeeName(),
                "payerName", message.payerName(),
                "amount", message.amount(),
                "message", "Você recebeu uma transferência de R$ " + message.amount().toPlainString()
                        + " enviada por " + message.payerName() + "."
        );

        restClient.post()
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();

        log.info("Notificação enviada com sucesso para payeeId={} (transferId={})",
                message.payeeId(), message.transferId());
    }
}
