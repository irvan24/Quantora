package com.quantora.backend.reflect.repository;

import com.quantora.backend.reflect.entity.InvestmentThesis;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvestmentThesisRepository extends JpaRepository<InvestmentThesis, Long> {

    List<InvestmentThesis> findAllByUserIdOrderByCreatedAtDesc(Long userId);

    Page<InvestmentThesis> findAllByUserId(Long userId, Pageable pageable);

    Page<InvestmentThesis> findAllByUserIdAndSymbol(Long userId, String symbol, Pageable pageable);

    Optional<InvestmentThesis> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);

    boolean existsByUserIdAndSymbol(Long userId, String symbol);

    void deleteAllByUserId(Long userId);
}
