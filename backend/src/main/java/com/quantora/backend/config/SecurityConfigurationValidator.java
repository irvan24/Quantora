package com.quantora.backend.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Fails fast at startup when the application is about to run with development-only
 * security settings outside of the dev/test profiles.
 */
@Component
public class SecurityConfigurationValidator {

    static final String DEV_JWT_SECRET = "quantora-dev-secret-key-change-in-production-min-32-chars";
    private static final Profiles RELAXED_PROFILES = Profiles.of("dev", "test");

    public SecurityConfigurationValidator(
            JwtProperties jwtProperties,
            CorsProperties corsProperties,
            AuthCookieProperties cookieProperties,
            FrontendProperties frontendProperties,
            MailProperties mailProperties,
            PublicDemoProperties publicDemoProperties,
            Environment environment
    ) {
        validate(
                jwtProperties,
                corsProperties,
                cookieProperties,
                frontendProperties,
                mailProperties,
                environment,
                publicDemoProperties.enabled()
        );
    }

    static void validate(
            JwtProperties jwtProperties,
            CorsProperties corsProperties,
            AuthCookieProperties cookieProperties,
            Environment environment
    ) {
        validate(jwtProperties, corsProperties, cookieProperties, null, null, environment);
    }

    static void validate(
            JwtProperties jwtProperties,
            CorsProperties corsProperties,
            AuthCookieProperties cookieProperties,
            FrontendProperties frontendProperties,
            MailProperties mailProperties,
            Environment environment
    ) {
        validate(jwtProperties, corsProperties, cookieProperties, frontendProperties, mailProperties, environment, false);
    }

    static void validate(
            JwtProperties jwtProperties,
            CorsProperties corsProperties,
            AuthCookieProperties cookieProperties,
            FrontendProperties frontendProperties,
            MailProperties mailProperties,
            Environment environment,
            boolean publicDemo
    ) {
        if (environment.acceptsProfiles(RELAXED_PROFILES)) {
            return;
        }
        if (DEV_JWT_SECRET.equals(jwtProperties.secret())) {
            throw new IllegalStateException(
                    "The development JWT secret cannot be used outside the dev profile. "
                            + "Set the JWT_SECRET environment variable to a random value of at least 32 characters."
            );
        }
        for (String origin : corsProperties.allowedOriginPatterns()) {
            if (isUnsafeProductionOrigin(origin)) {
                throw new IllegalStateException(
                        "CORS origin '" + origin + "' is not allowed outside the dev profile. "
                                + "Set CORS_ALLOWED_ORIGINS to exact https origins."
                );
            }
        }
        if (cookieProperties.enabled() && !cookieProperties.secure()) {
            throw new IllegalStateException(
                    "Auth cookies cannot be issued without the Secure attribute outside the dev profile. "
                            + "Set AUTH_COOKIES_SECURE to true (requires HTTPS)."
            );
        }
        if (frontendProperties != null) {
            String baseUrl = frontendProperties.frontendBaseUrl();
            if (baseUrl == null || baseUrl.isBlank() || !baseUrl.startsWith("https://")) {
                throw new IllegalStateException(
                        "FRONTEND_PUBLIC_URL must be an https origin outside the dev profile. "
                                + "Email links are built from this value, never from the Host header."
                );
            }
        }
        // Public demo keeps signup, verification and reset closed, so Resend is optional.
        // SAPIO_PUBLIC_DEMO=false keeps the production Resend requirements.
        if (mailProperties != null && !publicDemo) {
            if (!"resend".equalsIgnoreCase(mailProperties.provider())) {
                throw new IllegalStateException(
                        "MAIL_PROVIDER=stub is limited to the dev and test profiles. "
                                + "Set MAIL_PROVIDER=resend outside those profiles."
                );
            }
            if (!mailProperties.resend().apiKeyConfigured()) {
                throw new IllegalStateException(
                        "RESEND_API_KEY is required outside the dev profile when MAIL_PROVIDER=resend."
                );
            }
            String fromEmail = mailProperties.resend().fromEmail();
            if (fromEmail == null || fromEmail.isBlank()
                    || "onboarding@resend.dev".equalsIgnoreCase(fromEmail.trim())) {
                throw new IllegalStateException(
                        "RESEND_FROM_EMAIL must be a verified sender outside the dev profile."
                );
            }
        }
        String forwarded = environment.getProperty("server.forward-headers-strategy", "none");
        if (!"native".equalsIgnoreCase(forwarded) && !"framework".equalsIgnoreCase(forwarded)) {
            throw new IllegalStateException(
                    "FORWARD_HEADERS_STRATEGY must be native or framework outside the dev profile "
                            + "so rate limits see the client IP from a trusted reverse proxy."
            );
        }
    }

    static boolean isUnsafeProductionOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return true;
        }
        String value = origin.trim();
        return "*".equals(value)
                || value.startsWith("*.")
                || value.startsWith("http://");
    }
}
