package com.quantora.backend.auth.controller;

import com.quantora.backend.auth.dto.AuthResponse;
import com.quantora.backend.auth.dto.ForgotPasswordRequest;
import com.quantora.backend.auth.dto.LoginRequest;
import com.quantora.backend.auth.dto.RefreshRequest;
import com.quantora.backend.auth.dto.RegisterRequest;
import com.quantora.backend.auth.dto.ResendVerificationRequest;
import com.quantora.backend.auth.dto.ResetPasswordRequest;
import com.quantora.backend.auth.dto.UserResponse;
import com.quantora.backend.auth.dto.VerifyEmailRequest;
import com.quantora.backend.auth.dto.VerifyEmailStatusResponse;
import com.quantora.backend.common.exception.UnauthorizedException;
import com.quantora.backend.auth.security.AuthCookieService;
import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.auth.security.UserPrincipal;
import com.quantora.backend.auth.service.AuthService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletResponse response
    ) {
        return authService.register(request, response);
    }

    @PostMapping("/demo-session")
    public AuthResponse demoSession(HttpServletRequest request, HttpServletResponse response) {
        return authService.startDemoSession(request, response);
    }

    @PostMapping("/login")
    public AuthResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletResponse response
    ) {
        return authService.login(request, response);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(
            @Valid @RequestBody(required = false) RefreshRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response
    ) {
        String refreshToken = resolveRefreshToken(request, httpRequest);
        return authService.refresh(refreshToken, response);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @Valid @RequestBody(required = false) RefreshRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response
    ) {
        authService.logout(resolveRefreshToken(request, httpRequest), response);
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);
    }

    @GetMapping("/reset-password")
    public VerifyEmailStatusResponse inspectResetToken(@RequestParam(value = "token", required = false) String token) {
        return authService.inspectResetToken(token);
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
    }

    @GetMapping("/verify-email")
    public VerifyEmailStatusResponse inspectVerificationToken(@RequestParam(value = "token", required = false) String token) {
        return authService.inspectVerificationToken(token);
    }

    @PostMapping("/verify-email")
    public UserResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return authService.verifyEmail(request.token());
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendVerification(@Valid @RequestBody(required = false) ResendVerificationRequest request) {
        authService.resendVerification(currentUserIdOrNull(), request);
    }

    @GetMapping("/me")
    public UserResponse me(@CurrentUserId Long userId) {
        return authService.getCurrentUser(userId);
    }

    private static Long currentUserIdOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return principal.getId();
        }
        return null;
    }

    private static String resolveRefreshToken(RefreshRequest request, HttpServletRequest httpRequest) {
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            return request.refreshToken();
        }
        Cookie cookie = AuthCookieService.readCookie(httpRequest, AuthCookieService.REFRESH_COOKIE);
        if (cookie != null && cookie.getValue() != null && !cookie.getValue().isBlank()) {
            return cookie.getValue();
        }
        throw new UnauthorizedException();
    }
}
