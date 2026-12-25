package com.quantora.backend.auth.security;

import com.quantora.backend.config.PublicDemoProperties;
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

/**
 * Anonymous demo sessions may use Sapio conversation APIs. Every other authenticated
 * route stays closed, and a missing resource is reported as not found.
 */
@Component
public class AnonymousAccessFilter extends OncePerRequestFilter {

    private final PublicDemoProperties publicDemoProperties;

    public AnonymousAccessFilter(PublicDemoProperties publicDemoProperties) {
        this.publicDemoProperties = publicDemoProperties;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof UserPrincipal principal
                && principal.isAnonymous()
                && (!publicDemoProperties.enabled() || !allowed(request))) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"Not found\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean allowed(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.equals("/api/auth/me") || path.equals("/api/auth/logout") || path.equals("/api/auth/refresh")
                || path.equals("/api/auth/demo-session")) {
            return true;
        }
        if (path.equals("/api/conversations") || path.startsWith("/api/conversations/")) {
            return true;
        }
        if (path.equals("/api/platform/resource")) {
            return true;
        }
        if (path.equals("/api/research") || path.equals("/api/research/capabilities")) {
            return true;
        }
        return path.startsWith("/api/research/")
                && !path.startsWith("/api/research/visits")
                && !path.startsWith("/api/research/progress");
    }
}
