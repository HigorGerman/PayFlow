package com.payflow.integration.authorizer;

import com.payflow.domain.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpTransferAuthorizerTest {

    @Test
    void shouldAuthorizeWhenExternalServiceReturnsAuthorizationTrue() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://authorizer.test/api/v2/authorize");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpTransferAuthorizer authorizer = new HttpTransferAuthorizer(builder.build());

        UUID payer = UUID.randomUUID();
        UUID payee = UUID.randomUUID();
        server.expect(requestTo("http://authorizer.test/api/v2/authorize?payerId=" + payer + "&payeeId=" + payee + "&amount=50.00"))
                .andRespond(withSuccess("{\"status\":\"success\",\"data\":{\"authorization\":true}}", MediaType.APPLICATION_JSON));

        assertThatCode(() -> authorizer.authorize(payer, payee, new BigDecimal("50.00")))
                .doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void shouldThrow422WhenExternalServiceDeniesAuthorization() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://authorizer.test/api/v2/authorize");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpTransferAuthorizer authorizer = new HttpTransferAuthorizer(builder.build());

        UUID payer = UUID.randomUUID();
        UUID payee = UUID.randomUUID();
        server.expect(requestTo("http://authorizer.test/api/v2/authorize?payerId=" + payer + "&payeeId=" + payee + "&amount=50.00"))
                .andRespond(withSuccess("{\"status\":\"fail\",\"data\":{\"authorization\":false}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> authorizer.authorize(payer, payee, new BigDecimal("50.00")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("errorCode")
                .isEqualTo("TRANSFER_NOT_AUTHORIZED");
    }

    @Test
    void shouldThrow422WhenExternalServiceIsUnavailable() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://authorizer.test/api/v2/authorize");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpTransferAuthorizer authorizer = new HttpTransferAuthorizer(builder.build());

        UUID payer = UUID.randomUUID();
        UUID payee = UUID.randomUUID();
        server.expect(requestTo("http://authorizer.test/api/v2/authorize?payerId=" + payer + "&payeeId=" + payee + "&amount=50.00"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> authorizer.authorize(payer, payee, new BigDecimal("50.00")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("errorCode")
                .isEqualTo("TRANSFER_NOT_AUTHORIZED");
    }
}
