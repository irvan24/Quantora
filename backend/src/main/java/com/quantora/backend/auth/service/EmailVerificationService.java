package com.quantora.backend.auth.service;

import com.quantora.backend.auth.entity.EmailVerificationToken;
import com.quantora.backend.auth.exception.InvalidVerificationTokenException;
import com.quantora.backend.auth.repository.EmailVerificationTokenRepository;
import com.quantora.backend.auth.security.SecureTokens;
import com.quantora.backend.config.EmailVerificationProperties;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class EmailVerificationService {

    public enum TokenStatus {
        VALID,
        EXPIRED,
        INVALID,
        ALREADY_VERIFIED,
        ALREADY_USED
    }

    private final EmailVerificationTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final EmailVerificationProperties properties;

    public EmailVerificationService(
            EmailVerificationTokenRepository tokenRepository,
            UserRepository userRepository,
            EmailVerificationProperties properties
    ) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.properties = properties;
    }

    @Transactional
    public Optional<String> issueToken(User user) {
        if (user.isEmailVerified() || user.getDeletedAt() != null) {
            return Optional.empty();
        }
        tokenRepository.invalidateActiveForUser(user.getId());
        String raw = SecureTokens.generate();
        EmailVerificationToken entity = EmailVerificationToken.builder()
                .tokenHash(SecureTokens.hash(raw))
                .user(user)
                .expiresAt(LocalDateTime.now().plusSeconds(Math.max(1, properties.expirationMs() / 1000)))
                .used(false)
                .build();
        tokenRepository.save(entity);
        return Optional.of(raw);
    }

    @Transactional(readOnly = true)
    public boolean cooldownActive(Long userId) {
        if (properties.resendCooldownMs() <= 0) {
            return false;
        }
        return tokenRepository.findFirstByUser_IdOrderByCreatedAtDesc(userId)
                .map(token -> token.getCreatedAt() != null
                        && token.getCreatedAt().plusSeconds(Math.max(1, properties.resendCooldownMs() / 1000))
                        .isAfter(LocalDateTime.now()))
                .orElse(false);
    }

    /**
     * Inspects a token without consuming it, so mailbox link scanners cannot complete verification.
     */
    @Transactional(readOnly = true)
    public TokenStatus inspect(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return TokenStatus.INVALID;
        }
        Optional<EmailVerificationToken> found = tokenRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            return TokenStatus.INVALID;
        }
        EmailVerificationToken token = found.get();
        User user = token.getUser();
        if (user.getDeletedAt() != null) {
            return TokenStatus.INVALID;
        }
        if (user.isEmailVerified()) {
            return TokenStatus.ALREADY_VERIFIED;
        }
        if (token.isUsed()) {
            return TokenStatus.ALREADY_USED;
        }
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            return TokenStatus.EXPIRED;
        }
        return TokenStatus.VALID;
    }

    @Transactional
    public User consumeValidToken(String rawToken) {
        TokenStatus status = inspect(rawToken);
        if (status == TokenStatus.ALREADY_VERIFIED) {
            EmailVerificationToken token = tokenRepository.findByTokenHash(SecureTokens.hash(rawToken))
                    .orElseThrow(InvalidVerificationTokenException::new);
            return token.getUser();
        }
        if (status == TokenStatus.EXPIRED) {
            throw new InvalidVerificationTokenException("This verification link has expired");
        }
        if (status != TokenStatus.VALID) {
            throw new InvalidVerificationTokenException();
        }
        String hash = SecureTokens.hash(rawToken);
        int consumed = tokenRepository.consumeIfValid(hash, LocalDateTime.now());
        if (consumed != 1) {
            throw new InvalidVerificationTokenException();
        }
        EmailVerificationToken token = tokenRepository.findByTokenHash(hash)
                .orElseThrow(InvalidVerificationTokenException::new);
        User user = token.getUser();
        if (user.getDeletedAt() != null) {
            throw new InvalidVerificationTokenException();
        }
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(LocalDateTime.now());
        tokenRepository.invalidateActiveForUser(user.getId());
        return userRepository.save(user);
    }

    @Transactional
    public void invalidateForUser(Long userId) {
        tokenRepository.invalidateActiveForUser(userId);
    }

    @Transactional
    public void deleteForUser(Long userId) {
        tokenRepository.deleteByUser_Id(userId);
    }
}
