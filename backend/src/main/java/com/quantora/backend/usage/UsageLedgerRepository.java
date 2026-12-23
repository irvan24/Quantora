package com.quantora.backend.usage;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UsageLedgerRepository extends JpaRepository<UsageLedgerEntry, UsageLedgerEntry.Key> {

    boolean existsByUserIdAndOperationAndIdempotencyKey(Long userId, String operation, String idempotencyKey);

    void deleteByUserId(Long userId);
}
