package com.quantora.backend.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

@Entity
@Table(name = "demo_quota_counters")
@IdClass(DemoQuotaCounter.Key.class)
public class DemoQuotaCounter {

    @Id
    @Column(nullable = false, length = 16)
    private String scope;

    @Id
    @Column(name = "scope_key", nullable = false, length = 64)
    private String scopeKey;

    @Id
    @Column(nullable = false, length = 32)
    private String operation;

    @Id
    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(nullable = false)
    private int used;

    protected DemoQuotaCounter() {
    }

    public DemoQuotaCounter(String scope, String scopeKey, String operation, LocalDate periodStart) {
        this.scope = scope;
        this.scopeKey = scopeKey;
        this.operation = operation;
        this.periodStart = periodStart;
        this.used = 0;
    }

    public int getUsed() {
        return used;
    }

    public void increment() {
        used++;
    }

    public static class Key implements Serializable {
        private String scope;
        private String scopeKey;
        private String operation;
        private LocalDate periodStart;

        public Key() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(scope, key.scope)
                    && Objects.equals(scopeKey, key.scopeKey)
                    && Objects.equals(operation, key.operation)
                    && Objects.equals(periodStart, key.periodStart);
        }

        @Override
        public int hashCode() {
            return Objects.hash(scope, scopeKey, operation, periodStart);
        }
    }
}
