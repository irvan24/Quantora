package com.quantora.backend.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "generation_slots")
public class GenerationSlot {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 80)
    private String holder;

    @Column(name = "lease_until", nullable = false)
    private Instant leaseUntil;

    protected GenerationSlot() {
    }

    public GenerationSlot(Long userId, String holder, Instant leaseUntil) {
        this.userId = userId;
        this.holder = holder;
        this.leaseUntil = leaseUntil;
    }

    public String getHolder() {
        return holder;
    }

    public Instant getLeaseUntil() {
        return leaseUntil;
    }

    public void occupy(String holder, Instant leaseUntil) {
        this.holder = holder;
        this.leaseUntil = leaseUntil;
    }
}
