package com.payflow.observability;

import com.payflow.domain.enums.TransferType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class PayFlowMetrics {

    private final MeterRegistry registry;
    private final Counter depositsCounter;
    private final Counter idempotentReplaysCounter;
    private final DistributionSummary transferAmountSummary;
    private final Timer transferExecutionTimer;

    public PayFlowMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.depositsCounter = Counter.builder("payflow.deposits.completed")
                .description("Total de depósitos concluídos em carteiras")
                .register(registry);
        this.idempotentReplaysCounter = Counter.builder("payflow.transfers.idempotent_replays")
                .description("Total de requisições deduplicadas por Idempotency-Key")
                .register(registry);
        this.transferAmountSummary = DistributionSummary.builder("payflow.transfers.amount.brl")
                .baseUnit("BRL")
                .description("Distribuição de valores movimentados em transferências e estornos")
                .register(registry);
        this.transferExecutionTimer = Timer.builder("payflow.transfers.execution")
                .description("Latência de execução transacional das transferências")
                .register(registry);
    }

    public void recordDeposit(BigDecimal amount) {
        depositsCounter.increment();
    }

    public void recordTransferCompleted(TransferType type, BigDecimal amount) {
        Counter.builder("payflow.transfers.completed")
                .tag("type", type.name())
                .description("Total de transferências e estornos efetivados")
                .register(registry)
                .increment();
        transferAmountSummary.record(amount.doubleValue());
    }

    public void recordIdempotentReplay() {
        idempotentReplaysCounter.increment();
    }

    public void recordTransferRejected(String reasonCode) {
        Counter.builder("payflow.transfers.rejected")
                .tag("reason", reasonCode != null ? reasonCode : "UNKNOWN")
                .description("Total de transferências rejeitadas por regra de negócio ou conflito")
                .register(registry)
                .increment();
    }

    public void recordRateLimitBlocked(String scope) {
        Counter.builder("payflow.ratelimit.blocked")
                .tag("scope", scope)
                .description("Total de requisições bloqueadas pelo Rate Limiter")
                .register(registry)
                .increment();
    }

    public Timer transferExecutionTimer() {
        return transferExecutionTimer;
    }
}
