package com.quantora.backend.security.ratelimit;

import com.quantora.backend.auth.security.UserPrincipal;
import com.quantora.backend.config.ApiSecurityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Per-user limit for authenticated APIs, and a per-IP limit for the remaining
 * unauthenticated routes. Auth POSTs stay on {@link AuthRateLimitFilter}.
 */
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final int requestsPerUser;
    private final int requestsPerIp;

    public ApiRateLimitFilter(RateLimiter rateLimiter, ApiSecurityProperties properties) {
        this.rateLimiter = rateLimiter;
        this.requestsPerUser = properties.rateLimit().apiRequestsPerUser();
        this.requestsPerIp = properties.rateLimit().apiRequestsPerIp();
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return (path.startsWith("/api/auth/") && !path.equals("/api/auth/me"))
                || path.equals("/actuator/health")
                || path.startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean allowed;
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            allowed = rateLimiter.tryAcquire("api-user:" + principal.getId(), requestsPerUser);
            if (allowed && principal.isAnonymous()) {
                allowed = rateLimiter.tryAcquire("api-ip:" + ClientAddress.of(request), requestsPerIp);
            }
        } else {
            allowed = rateLimiter.tryAcquire("api-ip:" + ClientAddress.of(request), requestsPerIp);
        }
        if (!allowed) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(rateLimiter.retryAfterSeconds()));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"Too many requests. Please try again later.\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
