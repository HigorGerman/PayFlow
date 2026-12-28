package com.payflow.repository;

import com.payflow.domain.entity.Transfer;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    @Query(
            value = """
                    SELECT t FROM Transfer t
                    JOIN FETCH t.payer
                    JOIN FETCH t.payee
                    WHERE t.payer.id = :userId OR t.payee.id = :userId
                    """,
            countQuery = """
                    SELECT COUNT(t) FROM Transfer t
                    WHERE t.payer.id = :userId OR t.payee.id = :userId
                    """
    )
    Page<Transfer> findAllByUserId(@Param("userId") UUID userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM Transfer t
            JOIN FETCH t.payer
            JOIN FETCH t.payee
            WHERE t.id = :id
            """)
    Optional<Transfer> findByIdForUpdate(@Param("id") UUID id);
}
