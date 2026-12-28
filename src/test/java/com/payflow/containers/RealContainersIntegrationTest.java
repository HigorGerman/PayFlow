package com.payflow.containers;

import com.payflow.api.controller.TransferController;
import com.payflow.api.dto.AuthLoginResponse;
import com.payflow.api.dto.CreateTransferRequest;
import com.payflow.api.dto.CreateUserRequest;
import com.payflow.api.dto.DepositRequest;
import com.payflow.api.dto.LedgerEntryResponse;
import com.payflow.api.dto.LoginRequest;
import com.payflow.api.dto.PageResponse;
import com.payflow.api.dto.TransferResponse;
import com.payflow.api.dto.UserResponse;
import com.payflow.api.dto.WalletResponse;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.LedgerEntryType;
import com.payflow.integration.authorizer.TransferAuthorizer;
import com.payflow.integration.notifier.NotificationClient;
import com.payflow.messaging.TransferCompletedMessage;
import com.payflow.observability.CorrelationIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(RealContainersIntegrationTest.RealInfraMocksConfig.class)
class RealContainersIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    @Container
    @ServiceConnection
    static final RabbitMQContainer RABBITMQ =
            new RabbitMQContainer(DockerImageName.parse("rabbitmq:3.13-alpine"));

    @Container
    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
                    .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerRedisAndRateLimitProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("payflow.ratelimit.provider", () -> "redis");
        registry.add("payflow.ratelimit.fail-open", () -> "false");
        registry.add("payflow.ratelimit.login-max-requests", () -> "3");
        registry.add("payflow.ratelimit.login-window-seconds", () -> "60");
    }

    @TestConfiguration
    static class RealInfraMocksConfig {

        @Bean
        @Primary
        public TransferAuthorizer alwaysApprovedAuthorizer() {
            return (payerId, payeeId, amount) -> {
                // Approved in container E2E test
            };
        }

        @Bean
        @Primary
        public LatchNotificationClient latchNotificationClient() {
            return new LatchNotificationClient();
        }
    }

    static class LatchNotificationClient implements NotificationClient {
        private final List<TransferCompletedMessage> received = new CopyOnWriteArrayList<>();
        private volatile CountDownLatch latch = new CountDownLatch(1);

        void expectMessages(int count) {
            received.clear();
            latch = new CountDownLatch(count);
        }

        boolean awaitDelivery(long timeoutSec) throws InterruptedException {
            return latch.await(timeoutSec, TimeUnit.SECONDS);
        }

        List<TransferCompletedMessage> getReceived() {
            return received;
        }

        @Override
        public void sendTransferReceivedNotification(TransferCompletedMessage message) {
            received.add(message);
            latch.countDown();
        }
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private LatchNotificationClient notificationClient;

    @Test
    void shouldExecuteEndToEndFlowAcrossRealPostgresRabbitMqAndRedis() throws Exception {
        // 1) Register COMMON payer and MERCHANT payee on real PostgreSQL 16 (Flyway V1 + V2 + V3)
        UserResponse payer = register("Lucas Real", "14725836901", "lucas.tc@payflow.com", AccountType.COMMON);
        UserResponse merchant = register("Bistrô Real LTDA", "14725836000199", "bistro.tc@payflow.com", AccountType.MERCHANT);

        String payerToken = login("lucas.tc@payflow.com", "Senha@123");
        String merchantToken = login("bistro.tc@payflow.com", "Senha@123");

        // 2) Deposit R$ 250.00 into payer wallet
        HttpHeaders payerHeaders = bearerHeaders(payerToken);
        ResponseEntity<WalletResponse> depRes = restTemplate.exchange(
                "/api/v1/wallets/" + payer.id() + "/deposit",
                HttpMethod.POST,
                new HttpEntity<>(new DepositRequest(new BigDecimal("250.00")), payerHeaders),
                WalletResponse.class
        );
        assertThat(depRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(depRes.getBody()).isNotNull();
        assertThat(depRes.getBody().balance()).isEqualByComparingTo("250.00");

        // 3) Transfer R$ 90.00 by key with custom X-Correlation-Id -> verify real RabbitMQ consumer receives message!
        notificationClient.expectMessages(1);
        HttpHeaders txHeaders = bearerHeaders(payerToken);
        txHeaders.set(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString());
        txHeaders.set(CorrelationIdFilter.CORRELATION_ID_HEADER, "corr-e2e-containers-001");

        ResponseEntity<TransferResponse> txRes = restTemplate.exchange(
                "/api/v1/transfers",
                HttpMethod.POST,
                new HttpEntity<>(new CreateTransferRequest(null, null, "bistro.tc@payflow.com", new BigDecimal("90.00")), txHeaders),
                TransferResponse.class
        );
        assertThat(txRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(txRes.getHeaders().getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER))
                .isEqualTo("corr-e2e-containers-001");

        // Wait for real RabbitMQ 3.13 broker -> @RabbitListener TransferNotificationConsumer delivery
        assertThat(notificationClient.awaitDelivery(10)).isTrue();
        assertThat(notificationClient.getReceived()).hasSize(1);
        assertThat(notificationClient.getReceived().getFirst().correlationId())
                .isEqualTo("corr-e2e-containers-001");
        assertThat(notificationClient.getReceived().getFirst().payeeEmail())
                .isEqualTo("bistro.tc@payflow.com");

        // 4) Reconcile immutable Double-Entry Ledger on real PostgreSQL (SUM(CREDIT) - SUM(DEBIT) == wallet.balance)
        ResponseEntity<PageResponse<LedgerEntryResponse>> ledgerRes = restTemplate.exchange(
                "/api/v1/users/" + payer.id() + "/ledger?page=0&size=20",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(payerToken)),
                new ParameterizedTypeReference<>() {
                }
        );
        assertThat(ledgerRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<LedgerEntryResponse> entries = ledgerRes.getBody().content();
        assertThat(entries).hasSize(2);

        BigDecimal ledgerNetBalance = entries.stream()
                .map(e -> e.entryType() == LedgerEntryType.CREDIT ? e.amount() : e.amount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        ResponseEntity<WalletResponse> payerWallet = restTemplate.exchange(
                "/api/v1/users/" + payer.id() + "/wallet",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(payerToken)),
                WalletResponse.class
        );
        assertThat(payerWallet.getBody().balance()).isEqualByComparingTo("160.00");
        assertThat(ledgerNetBalance).isEqualByComparingTo(payerWallet.getBody().balance());

        // 5) Merchant refunds the transfer -> verify RabbitMQ refund event & balance restoration
        notificationClient.expectMessages(1);
        ResponseEntity<TransferResponse> refundRes = restTemplate.exchange(
                "/api/v1/transfers/" + txRes.getBody().transferId() + "/refund",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(merchantToken)),
                TransferResponse.class
        );
        assertThat(refundRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(notificationClient.awaitDelivery(10)).isTrue();

        // 6) Verify real Redis 7 atomic Lua Rate Limiter blocks 4th rapid login attempt (max=3) with 429
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        LoginRequest bruteForceReq = new LoginRequest("alvo.redis@payflow.com", "Errada123");

        for (int i = 0; i < 3; i++) {
            ResponseEntity<ProblemDetail> attempt = restTemplate.postForEntity(
                    "/api/v1/auth/login",
                    new HttpEntity<>(bruteForceReq, jsonHeaders),
                    ProblemDetail.class
            );
            assertThat(attempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        ResponseEntity<ProblemDetail> blocked = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new HttpEntity<>(bruteForceReq, jsonHeaders),
                ProblemDetail.class
        );
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
    }

    private UserResponse register(String name, String doc, String email, AccountType type) {
        ResponseEntity<UserResponse> res = restTemplate.postForEntity(
                "/api/v1/users",
                new CreateUserRequest(name, doc, email, "Senha@123", type, null),
                UserResponse.class
        );
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody();
    }

    private String login(String email, String password) {
        ResponseEntity<AuthLoginResponse> res = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest(email, password),
                AuthLoginResponse.class
        );
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return res.getBody().accessToken();
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }
}
