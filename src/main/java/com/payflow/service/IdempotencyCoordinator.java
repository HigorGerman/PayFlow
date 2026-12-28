package com.payflow.service;

import com.payflow.domain.entity.IdempotencyRecord;
import com.payflow.domain.enums.IdempotencyStatus;
import com.payflow.repository.IdempotencyRecordRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class IdempotencyCoordinator {

    private final IdempotencyRecordRepository repository;

    public IdempotencyCoordinator(IdempotencyRecordRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<IdempotencyRecord> findExisting(UUID idempotencyKey) {
        return repository.findById(idempotencyKey);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertProcessing(UUID idempotencyKey, String requestHash) {
        IdempotencyRecord record = new IdempotencyRecord(idempotencyKey, requestHash, Instant.now());
        repository.saveAndFlush(record);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releaseIfProcessing(UUID idempotencyKey) {
        repository.findById(idempotencyKey).ifPresent(record -> {
            if (record.getStatus() == IdempotencyStatus.PROCESSING) {
                repository.delete(record);
                repository.flush();
            }
        });
    }
}
