package com.quantora.backend.config;

import com.quantora.backend.auth.security.AnonymousAccessFilter;
import com.quantora.backend.auth.security.EmailVerificationFilter;
import com.quantora.backend.auth.security.JwtAuthenticationFilter;
import com.quantora.backend.security.ratelimit.ApiRateLimitFilter;
import com.quantora.backend.security.ratelimit.RateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import com.quantora.backend.config.ApiSecurityProperties;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_AUTH_ENDPOINTS = {
            "/api/auth/register",
            "/api/auth/login",
            "/api/auth/refresh",
            "/api/auth/logout",
            "/api/auth/forgot-password",
            "/api/auth/reset-password",
            "/api/auth/verify-email",
            "/api/auth/resend-verification",
            "/api/auth/demo-session"
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final EmailVerificationFilter emailVerificationFilter;
    private final AnonymousAccessFilter anonymousAccessFilter;
    private final JsonAuthenticationEntryPoint authenticationEntryPoint;
    private final CorsProperties corsProperties;
    private final ApiRateLimitFilter apiRateLimitFilter;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            EmailVerificationFilter emailVerificationFilter,
            AnonymousAccessFilter anonymousAccessFilter,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            CorsProperties corsProperties,
            RateLimiter rateLimiter,
            ApiSecurityProperties securityProperties
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.emailVerificationFilter = emailVerificationFilter;
        this.anonymousAccessFilter = anonymousAccessFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.corsProperties = corsProperties;
        this.apiRateLimitFilter = new ApiRateLimitFilter(rateLimiter, securityProperties);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(authenticationEntryPoint))
                // Pure JSON API: nothing is ever rendered or framed. HSTS keeps Spring's default
                // (sent on HTTPS requests, i.e. behind the TLS proxy with forwarded headers enabled).
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/verify-email", "/api/auth/reset-password").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        // The financial controller enforces a single-use attempt grant on each read.
                        .requestMatchers(HttpMethod.POST, "/internal/ai/financial/*", "/internal/ai/learn/search", "/internal/ai/learn/read").permitAll()
                        // The indexing controller requires a dedicated service credential.
                        .requestMatchers(HttpMethod.POST, "/internal/ai/rag/index", "/internal/ai/rag/activate",
                                "/internal/ai/rag/search", "/internal/ai/rag/visible-passages",
                                "/internal/ai/rag/public/search", "/internal/ai/rag/public/visible-passages").permitAll()
                        .requestMatchers("/internal/ai/rag/**").denyAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(apiRateLimitFilter, JwtAuthenticationFilter.class)
                .addFilterAfter(emailVerificationFilter, ApiRateLimitFilter.class)
                .addFilterAfter(anonymousAccessFilter, EmailVerificationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(corsProperties.allowedOriginPatterns());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setExposedHeaders(List.of("Authorization", "Retry-After"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
