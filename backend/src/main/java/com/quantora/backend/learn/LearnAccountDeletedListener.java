package com.quantora.backend.learn;

import com.quantora.backend.user.event.AccountDeletedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class LearnAccountDeletedListener {

    private final JdbcClient jdbc;

    LearnAccountDeletedListener(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void onAccountDeleted(AccountDeletedEvent event) {
        jdbc.sql("DELETE FROM learn_quiz_attempt WHERE user_id = :userId")
                .param("userId", event.userId())
                .update();
        jdbc.sql("DELETE FROM learn_progress WHERE user_id = :userId")
                .param("userId", event.userId())
                .update();
    }
}
