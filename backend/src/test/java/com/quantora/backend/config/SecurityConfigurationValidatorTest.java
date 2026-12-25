package com.quantora.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigurationValidatorTest {

    private static JwtProperties withSecret(String secret) {
        return new JwtProperties(secret, 900_000, 604_800_000);
    }

    private static CorsProperties httpsOrigin() {
        return new CorsProperties(List.of("https://app.quantora.test"));
    }

    private static AuthCookieProperties cookiesDisabled() {
        return new AuthCookieProperties(false, false, "Lax");
    }

    private static AuthCookieProperties secureCookies() {
        return new AuthCookieProperties(true, true, "Lax");
    }

    @Test
    void refusesTheDevelopmentSecretOutsideDevProfiles() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                withSecret(SecurityConfigurationValidator.DEV_JWT_SECRET), httpsOrigin(), cookiesDisabled(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void refusesTheDevelopmentSecretWhenNoProfileIsActive() {
        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                withSecret(SecurityConfigurationValidator.DEV_JWT_SECRET), httpsOrigin(), cookiesDisabled(), new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void allowsTheDevelopmentSecretInDevAndTestProfiles() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        MockEnvironment test = new MockEnvironment();
        test.setActiveProfiles("test");
        CorsProperties local = new CorsProperties(List.of("http://localhost:*"));

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                withSecret(SecurityConfigurationValidator.DEV_JWT_SECRET), local, cookiesDisabled(), dev)).doesNotThrowAnyException();
        assertThatCode(() -> SecurityConfigurationValidator.validate(
                withSecret(SecurityConfigurationValidator.DEV_JWT_SECRET), local, cookiesDisabled(), test)).doesNotThrowAnyException();
    }

    @Test
    void allowsAProductionSecretAndHttpsOrigin() {
        MockEnvironment prod = production();

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                withSecret("a-random-production-secret-of-sufficient-length-123"), httpsOrigin(), cookiesDisabled(), prod))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesOpenOrHttpOriginsOutsideDev() {
        MockEnvironment prod = production();
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, new CorsProperties(List.of("*")), cookiesDisabled(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CORS");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, new CorsProperties(List.of("http://localhost:*")), cookiesDisabled(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CORS");
    }

    @Test
    void refusesEnabledCookiesWithoutSecureOutsideDev() {
        MockEnvironment prod = production();
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), new AuthCookieProperties(true, false, "Lax"), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AUTH_COOKIES_SECURE");
    }

    @Test
    void allowsEnabledCookiesWithSecureOutsideDev() {
        MockEnvironment prod = production();
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), secureCookies(), prod))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesMissingForwardedHeadersOutsideDev() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FORWARD_HEADERS_STRATEGY");
    }

    private static MockEnvironment production() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        prod.setProperty("server.forward-headers-strategy", "native");
        return prod;
    }

    @Test
    void allowsDisabledOrInsecureCookiesInDevAndTestProfiles() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), new AuthCookieProperties(true, false, "Lax"), dev))
                .doesNotThrowAnyException();
    }

    @Test
    void classifiesUnsafeOrigins() {
        assertThat(SecurityConfigurationValidator.isUnsafeProductionOrigin("*")).isTrue();
        assertThat(SecurityConfigurationValidator.isUnsafeProductionOrigin("http://localhost:*")).isTrue();
        assertThat(SecurityConfigurationValidator.isUnsafeProductionOrigin("https://app.quantora.test")).isFalse();
        assertThat(SecurityConfigurationValidator.isUnsafeProductionOrigin("https://*.quantora.test")).isFalse();
    }

    @Test
    void refusesMissingHttpsFrontendUrlAndResendKeyOutsideDev() {
        MockEnvironment prod = production();
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");
        MailProperties resendWithoutKey = new MailProperties(
                "resend",
                new MailProperties.Resend("https://api.resend.com", "", "noreply@quantora.test", "Sapio")
        );
        MailProperties resendWithKey = new MailProperties(
                "resend",
                new MailProperties.Resend("https://api.resend.com", "re_test_key", "noreply@quantora.test", "Sapio")
        );
        MailProperties stub = new MailProperties(
                "stub",
                new MailProperties.Resend("https://api.resend.com", "re_test_key", "noreply@quantora.test", "Sapio")
        );
        MailProperties sandboxSender = new MailProperties(
                "resend",
                new MailProperties.Resend("https://api.resend.com", "re_test_key", "onboarding@resend.dev", "Sapio")
        );

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), new FrontendProperties(""), resendWithKey, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FRONTEND_PUBLIC_URL");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), new FrontendProperties("http://localhost:3001"), resendWithKey, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FRONTEND_PUBLIC_URL");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), new FrontendProperties("https://app.quantora.test"), resendWithoutKey, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_API_KEY");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), new FrontendProperties("https://app.quantora.test"), stub, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_PROVIDER");

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), new FrontendProperties("https://app.quantora.test"), sandboxSender, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_FROM_EMAIL");

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                secret,
                httpsOrigin(),
                cookiesDisabled(),
                new FrontendProperties("https://app.quantora.test"),
                resendWithKey,
                prod
        )).doesNotThrowAnyException();
    }

    @Test
    void publicDemoStartsWithoutResendWhileProductionStillRequiresIt() {
        MockEnvironment prod = production();
        JwtProperties secret = withSecret("a-random-production-secret-of-sufficient-length-123");
        FrontendProperties frontend = new FrontendProperties("https://app.quantora.test");
        MailProperties resendWithoutKey = new MailProperties(
                "resend",
                new MailProperties.Resend("https://api.resend.com", "", "onboarding@resend.dev", "Sapio")
        );
        MailProperties stub = new MailProperties(
                "stub",
                new MailProperties.Resend("https://api.resend.com", "", "onboarding@resend.dev", "Sapio")
        );
        MailProperties sandboxSender = new MailProperties(
                "resend",
                new MailProperties.Resend("https://api.resend.com", "re_test_key", "onboarding@resend.dev", "Sapio")
        );

        assertThatCode(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), frontend, resendWithoutKey, prod, true))
                .doesNotThrowAnyException();
        assertThatCode(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), frontend, stub, prod, true))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), frontend, resendWithoutKey, prod, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_API_KEY");
        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), frontend, stub, prod, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_PROVIDER");
        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                secret, httpsOrigin(), cookiesDisabled(), frontend, sandboxSender, prod, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_FROM_EMAIL");
        assertThatThrownBy(() -> SecurityConfigurationValidator.validate(
                withSecret(SecurityConfigurationValidator.DEV_JWT_SECRET),
                httpsOrigin(),
                cookiesDisabled(),
                frontend,
                resendWithoutKey,
                prod,
                true
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
