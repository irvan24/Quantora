package com.quantora.backend.mail;

public record TransactionalEmail(
        String to,
        String subject,
        String html,
        String text,
        String actionUrl
) {
}
