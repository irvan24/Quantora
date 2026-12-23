package com.quantora.backend.auth.service;

import com.quantora.backend.auth.repository.EmailVerificationTokenRepository;
import com.quantora.backend.auth.repository.PasswordResetTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Component
public class AuthTokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AuthTokenCleanupJob.class);

    private final EmailVerificationTokenRepository verificationTokens;
    private final PasswordResetTokenRepository resetTokens;

    public AuthTokenCleanupJob(
            EmailVerificationTokenRepository verificationTokens,
            PasswordResetTokenRepository resetTokens
    ) {
        this.verificationTokens = verificationTokens;
        this.resetTokens = resetTokens;
    }

    @Scheduled(cron = "${quantora.security.auth-token-cleanup-cron:0 15 3 * * *}")
    @Transactional
    public void purge() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime usedBefore = now.minusDays(2);
        int verification = verificationTokens.deleteExpiredOrUsed(now, usedBefore);
        int reset = resetTokens.deleteExpiredOrUsed(now, usedBefore);
        if (verification > 0 || reset > 0) {
            log.info("Purged {} verification tokens and {} reset tokens", verification, reset);
        }
    }
}
