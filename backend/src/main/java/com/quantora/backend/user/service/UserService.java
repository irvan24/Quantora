package com.quantora.backend.user.service;

import com.quantora.backend.auth.dto.UserResponse;
import com.quantora.backend.auth.security.AuthCookieService;
import com.quantora.backend.auth.security.SecureTokens;
import com.quantora.backend.auth.service.EmailVerificationService;
import com.quantora.backend.auth.service.PasswordResetService;
import com.quantora.backend.auth.service.RefreshTokenService;
import com.quantora.backend.config.FrontendProperties;
import com.quantora.backend.mail.MailDeliveryException;
import com.quantora.backend.mail.TransactionalMailService;
import com.quantora.backend.user.dto.ChangePasswordRequest;
import com.quantora.backend.user.dto.DeleteAccountRequest;
import com.quantora.backend.user.dto.UpdateProfileRequest;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.exception.InvalidCurrentPasswordException;
import com.quantora.backend.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final ActiveUsers activeUsers;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final AuthCookieService authCookieService;
    private final TransactionalMailService mailService;
    private final FrontendProperties frontendProperties;
    private final ApplicationEventPublisher events;

    public UserService(
            UserRepository userRepository,
            ActiveUsers activeUsers,
            PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokenService,
            PasswordResetService passwordResetService,
            EmailVerificationService emailVerificationService,
            AuthCookieService authCookieService,
            TransactionalMailService mailService,
            FrontendProperties frontendProperties,
            ApplicationEventPublisher events
    ) {
        this.userRepository = userRepository;
        this.activeUsers = activeUsers;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.authCookieService = authCookieService;
        this.mailService = mailService;
        this.frontendProperties = frontendProperties;
        this.events = events;
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = activeUsers.require(userId);
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        return UserResponse.from(userRepository.save(user));
    }

    /**
     * Revokes every refresh token for the account, the same as the email reset flow: a
     * changed password should not leave old sessions silently valid.
     */
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = activeUsers.require(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new InvalidCurrentPasswordException();
        }
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setAuthVersion(user.getAuthVersion() + 1);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(userId);
        passwordResetService.invalidateForUser(userId);
        try {
            mailService.sendPasswordChanged(user.getEmail(), frontendProperties.requireFrontendBaseUrl() + "/login");
        } catch (MailDeliveryException | IllegalStateException ignored) {
            // The password is already changed; a missing confirmation email must not roll that back.
        }
    }

    /**
     * Each module deletes the user's data in an {@link AccountDeletedEvent} listener running in
     * this transaction; the account row is then soft-deleted so references stay valid.
     */
    @Transactional
    public void deleteAccount(Long userId, DeleteAccountRequest request, HttpServletResponse response) {
        User user = activeUsers.require(userId);
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new InvalidCurrentPasswordException();
        }
        retireAccount(user);
        authCookieService.clearAuthCookies(response);
    }

    /**
     * Soft-deletes an inactive guest and asks each module to drop the data it owns.
     * Used by the scheduled public-demo cleanup; there is no password to check.
     */
    @Transactional
    public void purgeAnonymousAccount(Long userId) {
        User user = userRepository.findById(userId)
                .filter(account -> account.getDeletedAt() == null && account.isAnonymous())
                .orElse(null);
        if (user == null) {
            return;
        }
        retireAccount(user);
    }

    private void retireAccount(User user) {
        Long userId = user.getId();
        events.publishEvent(new AccountDeletedEvent(userId));
        user.setDeletedAt(LocalDateTime.now());
        user.setFirstName(null);
        user.setLastName(null);
        user.setEmail("deleted-" + user.getId() + "@invalid.quantora");
        user.setPassword(passwordEncoder.encode(SecureTokens.generate()));
        user.setEmailVerified(false);
        user.setEmailVerifiedAt(null);
        user.setOnboardingCompleted(false);
        user.setAuthVersion(user.getAuthVersion() + 1);
        user.setAnonymous(false);
        user.setDemoIp(null);
        userRepository.save(user);
        refreshTokenService.deleteAllForUser(userId);
        passwordResetService.deleteForUser(userId);
        emailVerificationService.deleteForUser(userId);
    }

}
