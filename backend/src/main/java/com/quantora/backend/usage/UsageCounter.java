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
@Table(name = "usage_counters")
@IdClass(UsageCounter.Key.class)
public class UsageCounter {

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Id
    @Column(nullable = false, length = 32)
    private String operation;

    @Id
    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(nullable = false)
    private int used;

    protected UsageCounter() {
    }

    public UsageCounter(Long userId, UsageOperation operation, LocalDate periodStart) {
        this.userId = userId;
        this.operation = operation.name();
        this.periodStart = periodStart;
        this.used = 0;
    }

    public Long getUserId() {
        return userId;
    }

    public int getUsed() {
        return used;
    }

    public void increment() {
        used++;
    }

    public static class Key implements Serializable {
        private Long userId;
        private String operation;
        private LocalDate periodStart;

        public Key() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(userId, key.userId)
                    && Objects.equals(operation, key.operation)
                    && Objects.equals(periodStart, key.periodStart);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, operation, periodStart);
        }
    }
}
