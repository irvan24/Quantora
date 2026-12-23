package com.quantora.backend.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Unverified accounts may sign in, inspect their session, resend verification, sign out,
 * and delete the account. Every other authenticated API stays closed until the email
 * address is confirmed.
 */
@Component
public class EmailVerificationFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_UNVERIFIED = Set.of(
            "/api/auth/me",
            "/api/auth/logout",
            "/api/auth/refresh",
            "/api/auth/resend-verification",
            "/api/auth/verify-email"
    );

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof UserPrincipal principal
                && principal.isEnabled()
                && !principal.isEmailVerified()
                && !isAllowed(request)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"Verify your email address to continue.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isAllowed(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (ALLOWED_UNVERIFIED.contains(path)) {
            return true;
        }
        return path.startsWith("/api/auth/verify-email")
                || path.startsWith("/actuator/health")
                || ("DELETE".equalsIgnoreCase(request.getMethod()) && "/api/users/me".equals(path));
    }
}
