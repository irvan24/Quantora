package com.quantora.backend.usage;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDate;
import java.util.Optional;

public interface DemoQuotaCounterRepository extends JpaRepository<DemoQuotaCounter, DemoQuotaCounter.Key> {

    Optional<DemoQuotaCounter> findByScopeAndScopeKeyAndOperationAndPeriodStart(
            String scope, String scopeKey, String operation, LocalDate periodStart);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DemoQuotaCounter> findForUpdateByScopeAndScopeKeyAndOperationAndPeriodStart(
            String scope, String scopeKey, String operation, LocalDate periodStart);
}
