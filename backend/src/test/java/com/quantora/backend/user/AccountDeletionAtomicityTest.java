package com.quantora.backend.user;

import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.repository.UserRepository;
import com.quantora.backend.watchlist.repository.WatchlistItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A module that fails to clean up must roll back the whole deletion, not leave it half done. */
@Import(AccountDeletionAtomicityTest.FailingCleanup.class)
class AccountDeletionAtomicityTest extends ApiTestSupport {

    static final AtomicLong FAIL_FOR_USER = new AtomicLong(-1);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WatchlistItemRepository watchlistItemRepository;

    @Test
    void aFailingCleanupRollsBackEverything() throws Exception {
        Session session = register(uniqueEmail("delete-atomic"));
        mockMvc.perform(jsonPost("/api/watchlist", Map.of("symbol", "AAPL")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated());
        Long userId = userRepository.findByEmailIgnoreCase(session.email()).orElseThrow().getId();
        FAIL_FOR_USER.set(userId);

        try {
            mockMvc.perform(delete("/api/users/me").contentType("application/json")
                            .content(json(Map.of("password", PASSWORD)))
                            .with(bearer(session.accessToken())))
                    .andExpect(status().isInternalServerError());
        } finally {
            FAIL_FOR_USER.set(-1);
        }

        assertThat(watchlistItemRepository.findAllByUserIdOrderByCreatedAtDesc(userId)).hasSize(1);
        assertThat(userRepository.findById(userId)).get().extracting(user -> user.getDeletedAt()).isNull();
    }

    @TestConfiguration
    static class FailingCleanup {

        @Bean
        Object failingAccountCleanup() {
            return new Object() {
                @EventListener
                @Order(Integer.MAX_VALUE)
                public void onAccountDeleted(AccountDeletedEvent event) {
                    if (event.userId() == FAIL_FOR_USER.get()) {
                        throw new IllegalStateException("cleanup failed");
                    }
                }
            };
        }
    }
}
