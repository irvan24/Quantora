package com.quantora.backend.auth.service;

import com.quantora.backend.auth.entity.PasswordResetToken;
import com.quantora.backend.auth.exception.InvalidResetTokenException;
import com.quantora.backend.auth.repository.PasswordResetTokenRepository;
import com.quantora.backend.auth.security.SecureTokens;
import com.quantora.backend.config.PasswordResetProperties;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class PasswordResetService {

    public enum TokenStatus {
        VALID,
        EXPIRED,
        INVALID,
        ALREADY_USED
    }

    private final PasswordResetTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final PasswordResetProperties properties;

    public PasswordResetService(
            PasswordResetTokenRepository tokenRepository,
            UserRepository userRepository,
            PasswordResetProperties properties
    ) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
        this.properties = properties;
    }

    /**
     * Creates a reset token when the account exists and can sign in with a password.
     * Returns the raw token only for delivery by email.
     */
    @Transactional
    public Optional<String> requestReset(String email) {
        Optional<User> user = userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.getDeletedAt() == null)
                .filter(u -> !u.isAnonymous())
                .filter(u -> u.getPassword() != null && !u.getPassword().isBlank());
        if (user.isEmpty()) {
            return Optional.empty();
        }
        tokenRepository.invalidateActiveForUser(user.get().getId());
        String raw = SecureTokens.generate();
        PasswordResetToken entity = PasswordResetToken.builder()
                .tokenHash(SecureTokens.hash(raw))
                .user(user.get())
                .expiresAt(LocalDateTime.now().plusSeconds(Math.max(1, properties.expirationMs() / 1000)))
                .used(false)
                .build();
        tokenRepository.save(entity);
        return Optional.of(raw);
    }

    @Transactional(readOnly = true)
    public TokenStatus inspect(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return TokenStatus.INVALID;
        }
        Optional<PasswordResetToken> found = tokenRepository.findByTokenHash(SecureTokens.hash(rawToken));
        if (found.isEmpty()) {
            return TokenStatus.INVALID;
        }
        PasswordResetToken token = found.get();
        User user = token.getUser();
        if (user.getDeletedAt() != null) {
            return TokenStatus.INVALID;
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
        if (status == TokenStatus.EXPIRED) {
            throw new InvalidResetTokenException();
        }
        if (status != TokenStatus.VALID) {
            throw new InvalidResetTokenException();
        }
        String hash = SecureTokens.hash(rawToken);
        int consumed = tokenRepository.consumeIfValid(hash, LocalDateTime.now());
        if (consumed != 1) {
            throw new InvalidResetTokenException();
        }
        PasswordResetToken token = tokenRepository.findByTokenHash(hash)
                .orElseThrow(InvalidResetTokenException::new);
        User user = token.getUser();
        if (user.getDeletedAt() != null) {
            throw new InvalidResetTokenException();
        }
        tokenRepository.invalidateActiveForUser(user.getId());
        return user;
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
