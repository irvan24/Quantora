package com.quantora.backend.auth.service;

import com.quantora.backend.auth.dto.AuthResponse;
import com.quantora.backend.auth.dto.ForgotPasswordRequest;
import com.quantora.backend.auth.dto.LoginRequest;
import com.quantora.backend.auth.dto.RegisterRequest;
import com.quantora.backend.auth.dto.ResendVerificationRequest;
import com.quantora.backend.auth.dto.ResetPasswordRequest;
import com.quantora.backend.auth.dto.UserResponse;
import com.quantora.backend.auth.dto.VerifyEmailStatusResponse;
import com.quantora.backend.auth.security.AuthCookieService;
import com.quantora.backend.config.EmailVerificationProperties;
import com.quantora.backend.config.FrontendProperties;
import com.quantora.backend.config.PasswordResetProperties;
import com.quantora.backend.mail.MailDeliveryException;
import com.quantora.backend.mail.TransactionalMailService;
import com.quantora.backend.auth.exception.EmailAlreadyExistsException;
import com.quantora.backend.auth.exception.InvalidCredentialsException;
import com.quantora.backend.auth.exception.InvalidRefreshTokenException;
import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.common.exception.UnauthorizedException;
import com.quantora.backend.auth.security.JwtService;
import com.quantora.backend.auth.security.UserPrincipal;
import com.quantora.backend.config.ApiSecurityProperties;
import com.quantora.backend.config.JwtProperties;
import com.quantora.backend.security.ratelimit.InMemoryRateLimiter;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final RefreshTokenService refreshTokenService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final AuthCookieService authCookieService;
    private final PasswordResetProperties passwordResetProperties;
    private final EmailVerificationProperties emailVerificationProperties;
    private final FrontendProperties frontendProperties;
    private final InMemoryRateLimiter rateLimiter;
    private final int loginAttemptsPerEmail;
    private final int mailRequestsPerEmail;
    private final TransactionalMailService mailService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JwtProperties jwtProperties,
            RefreshTokenService refreshTokenService,
            PasswordResetService passwordResetService,
            EmailVerificationService emailVerificationService,
            AuthCookieService authCookieService,
            PasswordResetProperties passwordResetProperties,
            EmailVerificationProperties emailVerificationProperties,
            FrontendProperties frontendProperties,
            InMemoryRateLimiter rateLimiter,
            ApiSecurityProperties securityProperties,
            TransactionalMailService mailService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.refreshTokenService = refreshTokenService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.authCookieService = authCookieService;
        this.passwordResetProperties = passwordResetProperties;
        this.emailVerificationProperties = emailVerificationProperties;
        this.frontendProperties = frontendProperties;
        this.rateLimiter = rateLimiter;
        this.loginAttemptsPerEmail = securityProperties.rateLimit().loginAttemptsPerEmail();
        this.mailRequestsPerEmail = securityProperties.rateLimit().mailRequestsPerEmail();
        this.mailService = mailService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request, HttpServletResponse response) {
        String email = request.email();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyExistsException();
        }

        User user = User.builder()
                .firstName(request.firstName())
                .lastName(request.lastName())
                .email(email)
                .password(passwordEncoder.encode(request.password()))
                .role(Role.USER)
                .emailVerified(false)
                .build();

        try {
            User savedUser = userRepository.saveAndFlush(user);
            log.info("auth.register.success userId={}", savedUser.getId());
            sendVerificationQuietly(savedUser);
            return issueAuthResponse(savedUser, response);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException();
        }
    }

    @Transactional
    public AuthResponse login(LoginRequest request, HttpServletResponse response) {
        String email = request.email();
        if (!rateLimiter.tryAcquire("login-email:" + email, loginAttemptsPerEmail)) {
            log.warn("auth.login.throttled email={}", maskEmail(email));
            throw new TooManyRequestsException("Too many requests. Please try again later.", rateLimiter.retryAfterSeconds());
        }

        User user = userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.getDeletedAt() == null)
                .orElse(null);

        if (user == null || !passwordEncoder.matches(request.password(), user.getPassword())) {
            log.warn("auth.login.failure email={}", maskEmail(email));
            throw new InvalidCredentialsException();
        }

        log.info("auth.login.success userId={}", user.getId());
        return issueAuthResponse(user, response);
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResponse refresh(String refreshToken, HttpServletResponse response) {
        User user = refreshTokenService.consumeRefreshToken(refreshToken);
        log.info("auth.refresh.success userId={}", user.getId());
        return issueAuthResponse(user, response);
    }

    @Transactional
    public void logout(String refreshToken, HttpServletResponse response) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revokeRefreshToken(refreshToken);
        }
        authCookieService.clearAuthCookies(response);
    }

    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        if (!rateLimiter.tryAcquire("mail-email:" + request.email(), mailRequestsPerEmail)) {
            log.warn("auth.password-reset.throttled email={}", maskEmail(request.email()));
            throw new TooManyRequestsException("Too many requests. Please try again later.", rateLimiter.retryAfterSeconds());
        }
        Optional<String> token = passwordResetService.requestReset(request.email());
        if (token.isEmpty()) {
            return;
        }
        try {
            mailService.sendPasswordReset(
                    request.email(),
                    actionUrl("/reset-password", token.get()),
                    Duration.ofMillis(passwordResetProperties.expirationMs())
            );
        } catch (MailDeliveryException ex) {
            log.warn("auth.password-reset.mail-failed");
        }
    }

    @Transactional(readOnly = true)
    public VerifyEmailStatusResponse inspectResetToken(String token) {
        return new VerifyEmailStatusResponse(passwordResetService.inspect(token).name().toLowerCase());
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        User user = passwordResetService.consumeValidToken(request.token());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setAuthVersion(user.getAuthVersion() + 1);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
        passwordResetService.invalidateForUser(user.getId());
        try {
            mailService.sendPasswordChanged(user.getEmail(), frontendProperties.requireFrontendBaseUrl() + "/login");
        } catch (MailDeliveryException | IllegalStateException ex) {
            log.warn("auth.password-reset.confirmation-mail-failed userId={}", user.getId());
        }
        log.info("auth.password-reset.success userId={}", user.getId());
    }

    @Transactional(readOnly = true)
    public VerifyEmailStatusResponse inspectVerificationToken(String token) {
        return new VerifyEmailStatusResponse(emailVerificationService.inspect(token).name().toLowerCase());
    }

    @Transactional
    public UserResponse verifyEmail(String token) {
        User user = emailVerificationService.consumeValidToken(token);
        log.info("auth.email-verification.success userId={}", user.getId());
        return UserResponse.from(user);
    }

    @Transactional
    public void resendVerification(Long userId, ResendVerificationRequest request) {
        User user;
        if (userId != null) {
            user = userRepository.findById(userId)
                    .filter(u -> u.getDeletedAt() == null)
                    .orElseThrow(UnauthorizedException::new);
        } else if (request != null && request.email() != null) {
            if (!rateLimiter.tryAcquire("mail-email:" + request.email(), mailRequestsPerEmail)) {
                throw new TooManyRequestsException("Too many requests. Please try again later.", rateLimiter.retryAfterSeconds());
            }
            user = userRepository.findByEmailIgnoreCase(request.email())
                    .filter(u -> u.getDeletedAt() == null)
                    .orElse(null);
            if (user == null) {
                return;
            }
        } else {
            return;
        }

        if (user.isEmailVerified()) {
            return;
        }
        if (!rateLimiter.tryAcquire("verify-resend:" + user.getId(), mailRequestsPerEmail)) {
            throw new TooManyRequestsException("Too many requests. Please try again later.", rateLimiter.retryAfterSeconds());
        }
        if (emailVerificationService.cooldownActive(user.getId())) {
            throw new TooManyRequestsException("Please wait before requesting another verification email.",
                    Math.max(1, emailVerificationProperties.resendCooldownMs() / 1000));
        }
        sendVerificationOrThrow(user);
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(Long userId) {
        User user = userRepository.findById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(UnauthorizedException::new);
        return UserResponse.from(user);
    }

    private void sendVerificationQuietly(User user) {
        try {
            sendVerificationOrThrow(user);
        } catch (RuntimeException ex) {
            log.warn("auth.email-verification.mail-failed userId={}", user.getId());
        }
    }

    private void sendVerificationOrThrow(User user) {
        Optional<String> token = emailVerificationService.issueToken(user);
        if (token.isEmpty()) {
            return;
        }
        mailService.sendEmailVerification(
                user.getEmail(),
                user.getFirstName(),
                actionUrl("/verify-email", token.get()),
                Duration.ofMillis(emailVerificationProperties.expirationMs())
        );
    }

    private String actionUrl(String path, String token) {
        String encoded = URLEncoder.encode(token, StandardCharsets.UTF_8);
        return frontendProperties.requireFrontendBaseUrl() + path + "?token=" + encoded;
    }

    private AuthResponse issueAuthResponse(User user, HttpServletResponse response) {
        UserPrincipal userPrincipal = UserPrincipal.from(user);
        String accessToken = jwtService.generateToken(userPrincipal);
        String refreshToken = refreshTokenService.createRefreshToken(user);
        authCookieService.writeAuthCookies(response, accessToken, refreshToken);
        boolean cookiesCarrySession = authCookieService.isEnabled();
        return AuthResponse.of(
                cookiesCarrySession ? null : accessToken,
                cookiesCarrySession ? null : refreshToken,
                jwtProperties.expirationMs(),
                UserResponse.from(user)
        );
    }

    static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        String local = email.substring(0, at);
        String visible = local.substring(0, Math.min(2, local.length()));
        return visible + "***" + email.substring(at);
    }
}
