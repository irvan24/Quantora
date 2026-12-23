package com.quantora.backend.usage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface UsageCounterRepository extends JpaRepository<UsageCounter, UsageCounter.Key> {

    Optional<UsageCounter> findByUserIdAndOperationAndPeriodStart(Long userId, String operation, LocalDate periodStart);

    void deleteByUserId(Long userId);
}
