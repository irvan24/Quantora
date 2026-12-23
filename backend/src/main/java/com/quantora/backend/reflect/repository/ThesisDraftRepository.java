package com.quantora.backend.reflect.repository;

import com.quantora.backend.reflect.entity.ThesisDraft;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ThesisDraftRepository extends JpaRepository<ThesisDraft, Long> {

    Optional<ThesisDraft> findByUserIdAndSymbol(Long userId, String symbol);

    void deleteByUserIdAndSymbol(Long userId, String symbol);

    boolean existsByUserIdAndSymbol(Long userId, String symbol);

    void deleteAllByUserId(Long userId);
}
