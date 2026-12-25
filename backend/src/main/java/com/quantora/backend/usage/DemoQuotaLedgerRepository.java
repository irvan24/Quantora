package com.quantora.backend.usage;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DemoQuotaLedgerRepository extends JpaRepository<DemoQuotaLedgerEntry, DemoQuotaLedgerEntry.Key> {

    boolean existsByUserIdAndOperationAndIdempotencyKey(Long userId, String operation, String idempotencyKey);

    void deleteByUserId(Long userId);
}
