package com.quantora.backend.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

@Entity
@Table(name = "demo_quota_ledger")
@IdClass(DemoQuotaLedgerEntry.Key.class)
public class DemoQuotaLedgerEntry {

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Id
    @Column(nullable = false, length = 32)
    private String operation;

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 80)
    private String idempotencyKey;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DemoQuotaLedgerEntry() {
    }

    public DemoQuotaLedgerEntry(Long userId, String operation, String idempotencyKey, LocalDate periodStart, Instant createdAt) {
        this.userId = userId;
        this.operation = operation;
        this.idempotencyKey = idempotencyKey;
        this.periodStart = periodStart;
        this.createdAt = createdAt;
    }

    public static class Key implements Serializable {
        private Long userId;
        private String operation;
        private String idempotencyKey;

        public Key() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(userId, key.userId)
                    && Objects.equals(operation, key.operation)
                    && Objects.equals(idempotencyKey, key.idempotencyKey);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, operation, idempotencyKey);
        }
    }
}
