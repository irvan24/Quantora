package com.quantora.backend.mail;

import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Builds Sapio transactional messages and hands them to the configured mail client.
 * New notification types should reuse {@link TransactionalEmailLayout}.
 */
@Service
public class TransactionalMailService {

    private final MailClient mailClient;

    public TransactionalMailService(MailClient mailClient) {
        this.mailClient = mailClient;
    }

    public void sendEmailVerification(String to, String firstName, String verifyUrl, Duration validFor) {
        String name = greetingName(firstName);
        String validity = humanDuration(validFor);
        String htmlBody = "<p>Hello " + TransactionalEmailLayout.escape(name) + ",</p>"
                + "<p>Welcome to Sapio. Confirm this email address to start using your workspace.</p>"
                + TransactionalEmailLayout.button(verifyUrl, "Verify email address")
                + "<p>This link expires in " + TransactionalEmailLayout.escape(validity) + ".</p>";
        String htmlFooter = "If you did not create a Sapio account, you can ignore this email.";
        String textBody = "Hello " + name + ",\n\n"
                + "Welcome to Sapio. Confirm this email address to start using your workspace:\n"
                + verifyUrl + "\n\n"
                + "This link expires in " + validity + ".";
        mailClient.send(new TransactionalEmail(
                to,
                "Verify your email address",
                TransactionalEmailLayout.html(
                        "Confirm your email address to start using Sapio.",
                        "Verify your email address",
                        htmlBody,
                        htmlFooter
                ),
                TransactionalEmailLayout.text("Verify your email address", textBody, htmlFooter),
                verifyUrl
        ));
    }

    public void sendPasswordReset(String to, String resetUrl, Duration validFor) {
        String validity = humanDuration(validFor);
        String htmlBody = "<p>We received a request to reset the password for your Sapio account.</p>"
                + TransactionalEmailLayout.button(resetUrl, "Reset password")
                + "<p>This link expires in " + TransactionalEmailLayout.escape(validity) + ".</p>";
        String htmlFooter = "If you did not request a password reset, you can ignore this email. Your password will stay the same.";
        String textBody = "We received a request to reset the password for your Sapio account.\n\n"
                + resetUrl + "\n\n"
                + "This link expires in " + validity + ".";
        mailClient.send(new TransactionalEmail(
                to,
                "Reset your password",
                TransactionalEmailLayout.html(
                        "Reset the password for your Sapio account.",
                        "Reset your password",
                        htmlBody,
                        htmlFooter
                ),
                TransactionalEmailLayout.text("Reset your password", textBody, htmlFooter),
                resetUrl
        ));
    }

    public void sendPasswordChanged(String to, String loginUrl) {
        String htmlBody = "<p>The password for your Sapio account was changed.</p>"
                + "<p>If you made this change, no further action is needed.</p>"
                + TransactionalEmailLayout.button(loginUrl, "Sign in to Sapio");
        String htmlFooter = "If you did not change your password, reset it immediately and contact support.";
        String textBody = "The password for your Sapio account was changed.\n\n"
                + "If you made this change, no further action is needed.\n"
                + "Sign in: " + loginUrl;
        mailClient.send(new TransactionalEmail(
                to,
                "Your password has been changed",
                TransactionalEmailLayout.html(
                        "The password for your Sapio account was changed.",
                        "Your password has been changed",
                        htmlBody,
                        htmlFooter
                ),
                TransactionalEmailLayout.text("Your password has been changed", textBody, htmlFooter),
                loginUrl
        ));
    }

    private static String greetingName(String firstName) {
        if (firstName == null || firstName.isBlank()) {
            return "there";
        }
        return firstName.trim();
    }

    static String humanDuration(Duration duration) {
        long hours = duration.toHours();
        if (hours >= 2 && duration.equals(Duration.ofHours(hours))) {
            return hours + " hours";
        }
        if (hours == 1 && duration.equals(Duration.ofHours(1))) {
            return "1 hour";
        }
        long minutes = Math.max(1, duration.toMinutes());
        return minutes == 1 ? "1 minute" : minutes + " minutes";
    }
}
