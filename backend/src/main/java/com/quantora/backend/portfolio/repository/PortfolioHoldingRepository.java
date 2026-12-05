package com.quantora.backend.portfolio.repository;

import com.quantora.backend.portfolio.entity.PortfolioHolding;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PortfolioHoldingRepository extends JpaRepository<PortfolioHolding, Long> {

    List<PortfolioHolding> findAllByUserIdOrderByCreatedAtAsc(Long userId);

    Optional<PortfolioHolding> findByUserIdAndSymbol(Long userId, String symbol);

    Optional<PortfolioHolding> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);

    void deleteAllByUserId(Long userId);
}
