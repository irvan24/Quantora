package com.quantora.backend.portfolio;

import com.quantora.backend.portfolio.dto.HoldingRequest;
import com.quantora.backend.portfolio.repository.PortfolioHoldingRepository;
import com.quantora.backend.portfolio.service.PortfolioService;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Concurrent adds of the same symbol merge into one row and none of them is lost. */
@SpringBootTest
@ActiveProfiles("test")
class PortfolioConcurrencyTest {

    @Autowired
    private PortfolioService portfolioService;

    @Autowired
    private PortfolioHoldingRepository holdingRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void concurrentAddsForTheSameSymbolAllCount() throws Exception {
        Long userId = userRepository.save(
                User.builder()
                        .firstName("Race")
                        .lastName("Tester")
                        .email("portfolio-race-" + System.nanoTime() + "@quantora.test")
                        .password("irrelevant")
                        .role(Role.USER)
                        .onboardingCompleted(true)
                        .build()
        ).getId();

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                    portfolioService.add(userId, new HoldingRequest("AAPL", BigDecimal.ONE, new BigDecimal("100"), null));
                } catch (Exception e) {
                    failures.incrementAndGet();
                }
            });
        }

        ready.await();
        go.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(failures).hasValue(0);
        assertThat(holdingRepository.findAllByUserIdOrderByCreatedAtAsc(userId))
                .singleElement()
                .satisfies(holding -> {
                    assertThat(holding.getShares()).isEqualByComparingTo(String.valueOf(threads));
                    assertThat(holding.getAveragePrice()).isEqualByComparingTo("100");
                });
    }
}
