package com.payflow.integration.authorizer;

import com.fasterxml.jackson.databind.JsonNode;
import com.payflow.domain.exception.BusinessRuleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class HttpTransferAuthorizer implements TransferAuthorizer {

    private static final Logger log = LoggerFactory.getLogger(HttpTransferAuthorizer.class);

    private final RestClient restClient;

    public HttpTransferAuthorizer(@Qualifier("authorizerRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public void authorize(UUID payerId, UUID payeeId, BigDecimal amount) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .queryParam("payerId", payerId)
                            .queryParam("payeeId", payeeId)
                            .queryParam("amount", amount.toPlainString())
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException ex) {
            log.warn("Falha ao consultar autorizador externo para payerId={}, payeeId={}: {}",
                    payerId, payeeId, ex.getMessage());
            throw new BusinessRuleException(
                    "TRANSFER_NOT_AUTHORIZED",
                    "Transferência não autorizada",
                    "O serviço autorizador externo negou ou está indisponível no momento."
            );
        }

        if (!isAuthorized(body)) {
            log.info("Transferência negada pelo autorizador externo para payerId={}, payeeId={}", payerId, payeeId);
            throw new BusinessRuleException(
                    "TRANSFER_NOT_AUTHORIZED",
                    "Transferência não autorizada",
                    "A transferência não foi autorizada pelo serviço autorizador externo."
            );
        }
    }

    private boolean isAuthorized(JsonNode body) {
        if (body == null || body.isNull()) {
            return false;
        }
        if (body.has("data") && body.get("data").has("authorization")) {
            return body.get("data").get("authorization").asBoolean(false);
        }
        if (body.has("authorized")) {
            return body.get("authorized").asBoolean(false);
        }
        if (body.has("authorization")) {
            return body.get("authorization").asBoolean(false);
        }
        if (body.has("message")) {
            return "Autorizado".equalsIgnoreCase(body.get("message").asText());
        }
        return false;
    }
}
