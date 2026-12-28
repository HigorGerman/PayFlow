package com.payflow.service;

import com.payflow.api.dto.CreateTransferRequest;
import com.payflow.api.dto.CreateUserRequest;
import com.payflow.api.dto.DepositRequest;
import com.payflow.api.dto.UserResponse;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.exception.BusinessRuleException;
import com.payflow.repository.IdempotencyRecordRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.OutboxEventRepository;
import com.payflow.repository.TransferRepository;
import com.payflow.repository.UserRepository;
import com.payflow.repository.WalletRepository;
import com.payflow.support.IntegrationStubsConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(IntegrationStubsConfig.class)
class TransferConcurrencyIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private WalletService walletService;

    @Autowired
    private TransferService transferService;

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

    @BeforeEach
    void cleanDatabase() {
        outboxEventRepository.deleteAllInBatch();
        idempotencyRecordRepository.deleteAllInBatch();
        ledgerEntryRepository.deleteAllInBatch();
        transferRepository.deleteAllInBatch();
        walletRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void shouldPreventNegativeBalanceUnderConcurrentTransfersFromSameAccount() throws Exception {
        UserResponse payer = userService.createUser(new CreateUserRequest(
                "Concorrência Origem", "70180290311", "origem@payflow.com", "Senha@123", AccountType.COMMON, null
        ));
        UserResponse payee = userService.createUser(new CreateUserRequest(
                "Concorrência Destino", "80290310422", "destino@payflow.com", "Senha@123", AccountType.MERCHANT, null
        ));

        // Initial balance = 100.00; 10 concurrent threads each attempt to transfer 30.00
        walletService.deposit(payer.id(), new DepositRequest(new BigDecimal("100.00")));

        int threadCount = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch startGun = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejectedInsufficientFunds = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    startGun.await(5, TimeUnit.SECONDS);
                    transferService.transfer(
                            payer.id(),
                            UUID.randomUUID(),
                            new CreateTransferRequest(payer.id(), payee.id(), null, new BigDecimal("30.00"))
                    );
                    succeeded.incrementAndGet();
                } catch (BusinessRuleException ex) {
                    if ("INSUFFICIENT_BALANCE".equals(ex.getErrorCode())) {
                        rejectedInsufficientFunds.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        startGun.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        // Only 3 transfers of 30.00 can succeed (90.00 total), leaving 10.00 in payer wallet
        assertThat(succeeded.get()).isEqualTo(3);
        assertThat(rejectedInsufficientFunds.get()).isEqualTo(7);
        assertThat(walletService.getWalletByUserId(payer.id()).balance()).isEqualByComparingTo("10.00");
        assertThat(walletService.getWalletByUserId(payee.id()).balance()).isEqualByComparingTo("90.00");
    }

    @Test
    void shouldAvoidDeadlocksAndPreserveMoneyConservationUnderBidirectionalTransfers() throws Exception {
        UserResponse userA = userService.createUser(new CreateUserRequest(
                "Usuário A", "90110220333", "usera@payflow.com", "Senha@123", AccountType.COMMON, null
        ));
        UserResponse userB = userService.createUser(new CreateUserRequest(
                "Usuário B", "91221331444", "userb@payflow.com", "Senha@123", AccountType.COMMON, null
        ));

        walletService.deposit(userA.id(), new DepositRequest(new BigDecimal("500.00")));
        walletService.deposit(userB.id(), new DepositRequest(new BigDecimal("500.00")));

        int transfersEachWay = 8;
        int totalThreads = transfersEachWay * 2;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch startGun = new CountDownLatch(1);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < transfersEachWay; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                startGun.await(5, TimeUnit.SECONDS);
                return transferService.transfer(
                        userA.id(),
                        UUID.randomUUID(),
                        new CreateTransferRequest(userA.id(), userB.id(), null, new BigDecimal("15.00"))
                );
            }));
            futures.add(pool.submit(() -> {
                ready.countDown();
                startGun.await(5, TimeUnit.SECONDS);
                return transferService.transfer(
                        userB.id(),
                        UUID.randomUUID(),
                        new CreateTransferRequest(userB.id(), userA.id(), null, new BigDecimal("10.00"))
                );
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        startGun.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        BigDecimal finalA = walletService.getWalletByUserId(userA.id()).balance();
        BigDecimal finalB = walletService.getWalletByUserId(userB.id()).balance();

        // A sent 8*15=120 and received 8*10=80 -> 500 - 40 = 460.00
        // B sent 8*10=80 and received 8*15=120 -> 500 + 40 = 540.00
        assertThat(finalA).isEqualByComparingTo("460.00");
        assertThat(finalB).isEqualByComparingTo("540.00");
        assertThat(finalA.add(finalB)).isEqualByComparingTo("1000.00");
    }
}
