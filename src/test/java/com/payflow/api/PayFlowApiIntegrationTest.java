package com.payflow.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.api.controller.TransferController;
import com.payflow.api.dto.AuthLoginResponse;
import com.payflow.api.dto.CreateTransferRequest;
import com.payflow.api.dto.CreateUserRequest;
import com.payflow.api.dto.DepositRequest;
import com.payflow.api.dto.LoginRequest;
import com.payflow.api.dto.TransferResponse;
import com.payflow.api.dto.UserResponse;
import com.payflow.domain.entity.OutboxEvent;
import com.payflow.domain.entity.User;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.OutboxStatus;
import com.payflow.messaging.OutboxPublisherService;
import com.payflow.messaging.TransferNotificationConsumer;
import com.payflow.observability.CorrelationIdFilter;
import com.payflow.ratelimit.RateLimiterService;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.OutboxEventRepository;
import com.payflow.repository.TransferRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.support.IntegrationStubsConfig;
import com.payflow.support.IntegrationStubsConfig.ControllableTransferAuthorizer;
import com.payflow.support.IntegrationStubsConfig.RecordingNotificationClient;
import com.payflow.support.IntegrationStubsConfig.RecordingRabbitTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationStubsConfig.class)
class PayFlowApiIntegrationTest {

    private static final String DEFAULT_PASSWORD = "Senha@123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private RateLimiterService rateLimiterService;

    @Autowired
    private OutboxPublisherService outboxPublisherService;

    @Autowired
    private TransferNotificationConsumer notificationConsumer;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ControllableTransferAuthorizer authorizer;

    @Autowired
    private RecordingRabbitTemplate rabbitTemplate;

    @Autowired
    private RecordingNotificationClient notificationClient;

    private record AuthenticatedAccount(UserResponse user, String token) {
        String bearer() {
            return "Bearer " + token;
        }
    }

    @BeforeEach
    void setUp() {
        outboxEventRepository.deleteAllInBatch();
        idempotencyRecordRepository.deleteAllInBatch();
        ledgerEntryRepository.deleteAllInBatch();
        transferRepository.deleteAllInBatch();
        walletRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        rateLimiterService.resetAll();
        authorizer.reset();
        rabbitTemplate.reset();
        notificationClient.reset();
    }

    @Test
    void shouldRegisterUserWithBCryptHashAutomaticWalletAndEnforceUniqueness() throws Exception {
        CreateUserRequest request = new CreateUserRequest(
                "Carlos Eduardo",
                "123.456.789-01",
                "Carlos@Email.com",
                "Segredo@123",
                AccountType.COMMON,
                null
        );

        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.document").value("12345678901"))
                .andExpect(jsonPath("$.email").value("carlos@email.com"))
                .andExpect(jsonPath("$.balance").value(0.00))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        UserResponse created = objectMapper.readValue(result.getResponse().getContentAsString(), UserResponse.class);
        User savedUser = userRepository.findById(created.id()).orElseThrow();
        assertThat(savedUser.getPasswordHash()).startsWith("$2a$");
        assertThat(passwordEncoder.matches("Segredo@123", savedUser.getPasswordHash())).isTrue();

        // RN01: Duplicate CPF even without punctuation mask -> 409 Conflict
        CreateUserRequest duplicateDoc = new CreateUserRequest(
                "Outro Nome",
                "12345678901",
                "outro@email.com",
                "Segredo@123",
                AccountType.COMMON,
                null
        );
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateDoc)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_DOCUMENT"));

        // RN01: Duplicate Email (case-insensitive) -> 409 Conflict
        CreateUserRequest duplicateEmail = new CreateUserRequest(
                "Outro Nome",
                "98765432100",
                "carlos@email.com",
                "Segredo@123",
                AccountType.COMMON,
                null
        );
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateEmail)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_EMAIL"));
    }

    @Test
    void shouldAuthenticateValidCredentialsRejectInvalidLoginAndProtectEndpointsWithJwt() throws Exception {
        AuthenticatedAccount alice = createAndLogin("Alice Silva", "10120230344", "alice.auth@payflow.com", AccountType.COMMON);
        AuthenticatedAccount bob = createAndLogin("Bob Santos", "20230340455", "bob.auth@payflow.com", AccountType.COMMON);

        // Wrong password -> 401 INVALID_CREDENTIALS
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("alice.auth@payflow.com", "SenhaErrada!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));

        // Unknown email -> 401 INVALID_CREDENTIALS
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("inexistente@payflow.com", DEFAULT_PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));

        // Unauthenticated call to protected wallet endpoint -> 401 UNAUTHORIZED ProblemDetail
        mockMvc.perform(get("/api/v1/users/{id}/wallet", alice.user().id()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        // Trying to read Bob's wallet with Alice's JWT -> 403 FORBIDDEN_ACCOUNT_ACCESS
        mockMvc.perform(get("/api/v1/users/{id}/wallet", bob.user().id())
                        .header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_ACCOUNT_ACCESS"));

        // Trying to spoof payerId = Bob while authenticated as Alice -> 403 PAYER_TOKEN_MISMATCH
        deposit(alice, "100.00");
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, alice.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(bob.user().id(), alice.user().id(), null, new BigDecimal("10.00")))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("PAYER_TOKEN_MISMATCH"));

        // OpenAPI docs and root API status remain publicly accessible
        mockMvc.perform(get("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("2.0.0"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    @Test
    void shouldLookupRecipientByEmailOrDocumentAndExecuteTransferByKey() throws Exception {
        AuthenticatedAccount payer = createAndLogin("Marina Comum", "11122233344", "marina@payflow.com", AccountType.COMMON);
        AuthenticatedAccount merchant = createAndLogin("Loja Tech LTDA", "12345678000199", "loja@payflow.com", AccountType.MERCHANT);
        deposit(payer, "300.00");

        // Lookup by e-mail
        mockMvc.perform(get("/api/v1/users/lookup")
                        .param("key", "loja@payflow.com")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(merchant.user().id().toString()))
                .andExpect(jsonPath("$.fullName").value("Loja Tech LTDA"))
                .andExpect(jsonPath("$.maskedDocument").value("12.***.678/0001-**"))
                .andExpect(jsonPath("$.accountType").value("MERCHANT"));

        // Lookup by formatted CNPJ
        mockMvc.perform(get("/api/v1/users/lookup")
                        .param("key", "12.345.678/0001-99")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(merchant.user().id().toString()));

        // Transfer using ONLY payeeKey (payerId inferred securely from JWT!)
        UUID idempotencyKey = UUID.randomUUID();
        CreateTransferRequest transferByKey = new CreateTransferRequest(null, null, "loja@payflow.com", new BigDecimal("125.50"));

        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, idempotencyKey.toString())
                        .header(CorrelationIdFilter.CORRELATION_ID_HEADER, "corr-payflow-test-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transferByKey)))
                .andExpect(status().isCreated())
                .andExpect(header().string(TransferController.IDEMPOTENT_REPLAYED_HEADER, "false"))
                .andExpect(header().string(CorrelationIdFilter.CORRELATION_ID_HEADER, "corr-payflow-test-123"))
                .andExpect(jsonPath("$.payerId").value(payer.user().id().toString()))
                .andExpect(jsonPath("$.payeeId").value(merchant.user().id().toString()))
                .andExpect(jsonPath("$.amount").value(125.50))
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.refunded").value(false))
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Verify updated balances
        mockMvc.perform(get("/api/v1/users/{id}/wallet", payer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(174.50));

        mockMvc.perform(get("/api/v1/users/{id}/wallet", merchant.user().id())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(125.50));

        // Verify RabbitMQ Outbox published with end-to-end correlationId and consumer forwards notification
        assertThat(rabbitTemplate.getPublishedMessages()).hasSize(1);
        assertThat(rabbitTemplate.getPublishedMessages().getFirst().correlationId()).isEqualTo("corr-payflow-test-123");
        notificationConsumer.handleTransferCompleted(
                rabbitTemplate.getPublishedMessages().getFirst(),
                rabbitTemplate.getPublishedMessages().getFirst().correlationId()
        );
        assertThat(notificationClient.getDeliveredNotifications()).hasSize(1);
        assertThat(notificationClient.getDeliveredNotifications().getFirst().payeeEmail()).isEqualTo("loja@payflow.com");

        // Verify Double-Entry Ledger includes Deposit + Transfer with running balanceAfter
        mockMvc.perform(get("/api/v1/users/{id}/ledger?page=0&size=10", payer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].operationType").value("TRANSFER"))
                .andExpect(jsonPath("$.content[0].entryType").value("DEBIT"))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(174.50))
                .andExpect(jsonPath("$.content[1].operationType").value("DEPOSIT"))
                .andExpect(jsonPath("$.content[1].entryType").value("CREDIT"))
                .andExpect(jsonPath("$.content[1].balanceAfter").value(300.00));

        mockMvc.perform(get("/api/v1/users/{id}/ledger?page=0&size=10", merchant.user().id())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].operationType").value("TRANSFER"))
                .andExpect(jsonPath("$.content[0].entryType").value("CREDIT"))
                .andExpect(jsonPath("$.content[0].refundable").value(true))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(125.50));

        // Verify statement for payer (SENT) and merchant (RECEIVED)
        mockMvc.perform(get("/api/v1/users/{id}/transfers?page=0&size=10", payer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].direction").value("SENT"))
                .andExpect(jsonPath("$.content[0].type").value("TRANSFER"))
                .andExpect(jsonPath("$.content[0].payeeName").value("Loja Tech LTDA"));

        mockMvc.perform(get("/api/v1/users/{id}/transfers?page=0&size=10", merchant.user().id())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].direction").value("RECEIVED"))
                .andExpect(jsonPath("$.content[0].payerName").value("Marina Comum"));
    }

    @Test
    void shouldRefundTransferOnceOnlyByOriginalPayeePreserveHistoryAndPublishEvent() throws Exception {
        AuthenticatedAccount customer = createAndLogin("Cliente Comum", "31341451566", "cliente@payflow.com", AccountType.COMMON);
        AuthenticatedAccount merchant = createAndLogin("Cafeteria Especial", "45678901000122", "cafe@payflow.com", AccountType.MERCHANT);
        AuthenticatedAccount bystander = createAndLogin("Terceiro", "71781891900", "terceiro@payflow.com", AccountType.COMMON);

        deposit(customer, "200.00");

        // Customer transfers 80.00 to Merchant
        MvcResult txRes = mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(null, null, "cafe@payflow.com", new BigDecimal("80.00")))))
                .andExpect(status().isCreated())
                .andReturn();
        TransferResponse originalTransfer = objectMapper.readValue(txRes.getResponse().getContentAsString(), TransferResponse.class);

        // 1) Original payer (who sent, not received) attempts refund -> 403 REFUND_ONLY_BY_PAYEE
        mockMvc.perform(post("/api/v1/transfers/{id}/refund", originalTransfer.transferId())
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("REFUND_ONLY_BY_PAYEE"));

        // 2) Unrelated third-party attempts refund -> 403 REFUND_ONLY_BY_PAYEE
        mockMvc.perform(post("/api/v1/transfers/{id}/refund", originalTransfer.transferId())
                        .header(HttpHeaders.AUTHORIZATION, bystander.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("REFUND_ONLY_BY_PAYEE"));

        // 3) Original payee (Merchant!) executes refund -> 200 OK, creates reverse REFUND record
        MvcResult refundRes = mockMvc.perform(post("/api/v1/transfers/{id}/refund", originalTransfer.transferId())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("REFUND"))
                .andExpect(jsonPath("$.originalTransferId").value(originalTransfer.transferId().toString()))
                .andExpect(jsonPath("$.payerId").value(merchant.user().id().toString()))
                .andExpect(jsonPath("$.payeeId").value(customer.user().id().toString()))
                .andExpect(jsonPath("$.amount").value(80.00))
                .andReturn();
        TransferResponse refundTransfer = objectMapper.readValue(refundRes.getResponse().getContentAsString(), TransferResponse.class);

        // Verify balances restored (customer = 200.00, merchant = 0.00)
        mockMvc.perform(get("/api/v1/users/{id}/wallet", customer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(jsonPath("$.balance").value(200.00));
        mockMvc.perform(get("/api/v1/users/{id}/wallet", merchant.user().id())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(jsonPath("$.balance").value(0.00));

        // Verify history preserved (2 records: original marked refunded=true + new REFUND record) and 2 Outbox notifications sent
        assertThat(transferRepository.count()).isEqualTo(2);
        assertThat(rabbitTemplate.getPublishedMessages()).hasSize(2);

        // 4) Duplicate refund attempt on same original transfer -> 422 TRANSFER_ALREADY_REFUNDED
        mockMvc.perform(post("/api/v1/transfers/{id}/refund", originalTransfer.transferId())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("TRANSFER_ALREADY_REFUNDED"));

        // 5) Attempting to refund the REFUND record itself -> 422 CANNOT_REFUND_A_REFUND
        mockMvc.perform(post("/api/v1/transfers/{id}/refund", refundTransfer.transferId())
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_REFUND_A_REFUND"));
    }

    @Test
    void shouldEnforceMerchantRestrictionSelfTransferInsufficientFundsAndAuthorizerRollback() throws Exception {
        AuthenticatedAccount common = createAndLogin("João Comum", "22233344455", "joao@payflow.com", AccountType.COMMON);
        AuthenticatedAccount merchant = createAndLogin("Padaria Central", "99887766000155", "padaria@payflow.com", AccountType.MERCHANT);

        deposit(common, "100.00");
        deposit(merchant, "200.00");

        // RN02: Merchant cannot send money -> 422
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(merchant.user().id(), common.user().id(), null, new BigDecimal("50.00")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("MERCHANT_CANNOT_TRANSFER"));

        // RN03: Self-transfer -> 422
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, common.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(common.user().id(), common.user().id(), null, new BigDecimal("10.00")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("SELF_TRANSFER_NOT_ALLOWED"));

        // RN05: Insufficient balance -> 422
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, common.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(common.user().id(), merchant.user().id(), null, new BigDecimal("150.00")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"));

        // RN06 + RN07: External authorizer denies -> 422 & full rollback
        authorizer.setAuthorized(false);
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, common.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(common.user().id(), merchant.user().id(), null, new BigDecimal("40.00")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("TRANSFER_NOT_AUTHORIZED"));

        // Verify neither wallet balance changed and zero transfers/events were persisted
        mockMvc.perform(get("/api/v1/users/{id}/wallet", common.user().id())
                        .header(HttpHeaders.AUTHORIZATION, common.bearer()))
                .andExpect(jsonPath("$.balance").value(100.00));
        mockMvc.perform(get("/api/v1/users/{id}/wallet", merchant.user().id())
                        .header(HttpHeaders.AUTHORIZATION, merchant.bearer()))
                .andExpect(jsonPath("$.balance").value(200.00));
        assertThat(transferRepository.count()).isZero();
        assertThat(rabbitTemplate.getPublishedMessages()).isEmpty();
    }

    @Test
    void shouldGuaranteeIdempotencyOnReplayPayloadMismatchAndInFlightConflict() throws Exception {
        AuthenticatedAccount payer = createAndLogin("Alice", "33344455566", "alice@payflow.com", AccountType.COMMON);
        AuthenticatedAccount payee = createAndLogin("Bob", "44455566677", "bob@payflow.com", AccountType.COMMON);
        deposit(payer, "200.00");

        UUID idempotencyKey = UUID.randomUUID();
        CreateTransferRequest request = new CreateTransferRequest(payer.user().id(), payee.user().id(), null, new BigDecimal("75.00"));

        // First call executes transfer
        MvcResult first = mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, idempotencyKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string(TransferController.IDEMPOTENT_REPLAYED_HEADER, "false"))
                .andReturn();
        TransferResponse firstResponse = objectMapper.readValue(first.getResponse().getContentAsString(), TransferResponse.class);

        // Second call with SAME Idempotency-Key returns exact original response without re-debiting
        MvcResult replay = mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, idempotencyKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string(TransferController.IDEMPOTENT_REPLAYED_HEADER, "true"))
                .andReturn();
        TransferResponse replayResponse = objectMapper.readValue(replay.getResponse().getContentAsString(), TransferResponse.class);

        assertThat(replayResponse).isEqualTo(firstResponse);
        mockMvc.perform(get("/api/v1/users/{id}/wallet", payer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(jsonPath("$.balance").value(125.00));
        assertThat(transferRepository.count()).isEqualTo(1);

        // Reusing SAME Idempotency-Key with DIFFERENT amount -> 409 Conflict
        CreateTransferRequest mutatedRequest = new CreateTransferRequest(payer.user().id(), payee.user().id(), null, new BigDecimal("10.00"));
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, idempotencyKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mutatedRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_KEY_PAYLOAD_MISMATCH"));

        // In-flight PROCESSING conflict -> 409 Conflict
        UUID inFlightKey = UUID.randomUUID();
        CountDownLatch insideAuthorizer = new CountDownLatch(1);
        CountDownLatch allowFinish = new CountDownLatch(1);
        authorizer.setHook(ignored -> {
            insideAuthorizer.countDown();
            try {
                allowFinish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        CreateTransferRequest inFlightReq = new CreateTransferRequest(payer.user().id(), payee.user().id(), null, new BigDecimal("25.00"));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<MvcResult> backgroundCall = executor.submit(() -> mockMvc.perform(post("/api/v1/transfers")
                            .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                            .header(TransferController.IDEMPOTENCY_KEY_HEADER, inFlightKey.toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(inFlightReq)))
                    .andReturn());

            assertThat(insideAuthorizer.await(5, TimeUnit.SECONDS)).isTrue();

            // Parallel duplicate request while first is PROCESSING must receive 409 Conflict
            mockMvc.perform(post("/api/v1/transfers")
                            .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                            .header(TransferController.IDEMPOTENCY_KEY_HEADER, inFlightKey.toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(inFlightReq)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_IN_PROGRESS"));

            allowFinish.countDown();
            assertThat(backgroundCall.get(5, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(201);
        } finally {
            allowFinish.countDown();
            executor.shutdownNow();
            authorizer.reset();
        }
    }

    @Test
    void shouldNotRollbackTransferWhenRabbitMqIsUnavailableAndShouldRecoverViaOutbox() throws Exception {
        AuthenticatedAccount payer = createAndLogin("Pedro", "55566677788", "pedro@payflow.com", AccountType.COMMON);
        AuthenticatedAccount payee = createAndLogin("Clara", "66677788899", "clara@payflow.com", AccountType.COMMON);
        deposit(payer, "100.00");

        // RN10: Simulate RabbitMQ down at transfer commit time
        rabbitTemplate.setSimulateBrokerDown(true);

        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(payer.user().id(), payee.user().id(), null, new BigDecimal("60.00")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Transfer MUST remain committed in database!
        mockMvc.perform(get("/api/v1/users/{id}/wallet", payer.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payer.bearer()))
                .andExpect(jsonPath("$.balance").value(40.00));
        mockMvc.perform(get("/api/v1/users/{id}/wallet", payee.user().id())
                        .header(HttpHeaders.AUTHORIZATION, payee.bearer()))
                .andExpect(jsonPath("$.balance").value(60.00));

        List<OutboxEvent> pendingEvents = outboxEventRepository.findAll();
        assertThat(pendingEvents).hasSize(1);
        assertThat(pendingEvents.getFirst().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(rabbitTemplate.getPublishedMessages()).isEmpty();

        // Broker recovers -> Outbox relay publishes pending event
        rabbitTemplate.setSimulateBrokerDown(false);
        outboxPublisherService.publishSingleSafely(pendingEvents.getFirst().getId());

        OutboxEvent updated = outboxEventRepository.findById(pendingEvents.getFirst().getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(rabbitTemplate.getPublishedMessages()).hasSize(1);
    }

    @Test
    void shouldReturn400ProblemDetailForMissingHeaderInvalidFieldsAnd404ForUnknownRecipient() throws Exception {
        AuthenticatedAccount user = createAndLogin("Validação", "12312312399", "validacao@payflow.com", AccountType.COMMON);

        // Missing Idempotency-Key header -> 400
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(null, UUID.randomUUID(), null, new BigDecimal("10.00")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errorCode").value("MISSING_IDEMPOTENCY_KEY"));

        // Invalid UUID in Idempotency-Key -> 400
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, "nao-eh-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(null, UUID.randomUUID(), null, new BigDecimal("10.00")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_IDEMPOTENCY_KEY"));

        // Amount <= 0 -> 400
        mockMvc.perform(post("/api/v1/transfers")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .header(TransferController.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTransferRequest(null, UUID.randomUUID(), null, BigDecimal.ZERO))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        // Unknown recipient key lookup -> 404
        mockMvc.perform(get("/api/v1/users/lookup")
                        .param("key", "desconhecido@payflow.com")
                        .header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.errorCode").value("RECIPIENT_NOT_FOUND"));
    }

    @Test
    void shouldAllowCorsPreflightFromLocalhost3000WithAuthorizationAndIdempotencyHeaders() throws Exception {
        mockMvc.perform(options("/api/v1/transfers")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type, Idempotency-Key, X-Correlation-Id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
                .andExpect(header().string("Access-Control-Expose-Headers", "X-Idempotent-Replayed, X-Correlation-Id, Retry-After, Location"));
    }

    @Test
    void shouldEnforceLoginRateLimitAndExposeActuatorMetrics() throws Exception {
        // Default login-max-requests in application-test.yml is 10 per minute
        LoginRequest badAttempt = new LoginRequest("ratelimit.alvo@payflow.com", "SenhaErrada");
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badAttempt)))
                    .andExpect(status().isUnauthorized());
        }

        // 11th attempt must be blocked with 429 Too Many Requests + Retry-After header + correlationId
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(CorrelationIdFilter.CORRELATION_ID_HEADER, "corr-ratelimit-429")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badAttempt)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.correlationId").value("corr-ratelimit-429"));

        // Custom Micrometer metric is available
        mockMvc.perform(get("/actuator/metrics/payflow.ratelimit.blocked"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("payflow.ratelimit.blocked"));
    }

    private AuthenticatedAccount createAndLogin(String name, String document, String email, AccountType type) throws Exception {
        CreateUserRequest request = new CreateUserRequest(name, document, email, DEFAULT_PASSWORD, type, null);
        MvcResult res = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        UserResponse created = objectMapper.readValue(res.getResponse().getContentAsString(), UserResponse.class);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, DEFAULT_PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        AuthLoginResponse auth = objectMapper.readValue(loginRes.getResponse().getContentAsString(), AuthLoginResponse.class);
        return new AuthenticatedAccount(created, auth.accessToken());
    }

    private void deposit(AuthenticatedAccount account, String amount) throws Exception {
        mockMvc.perform(post("/api/v1/wallets/{userId}/deposit", account.user().id())
                        .header(HttpHeaders.AUTHORIZATION, account.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepositRequest(new BigDecimal(amount)))))
                .andExpect(status().isOk());
    }
}
