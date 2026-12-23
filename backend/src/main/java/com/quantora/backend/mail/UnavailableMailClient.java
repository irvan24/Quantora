package com.quantora.backend.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Used when no mail provider is configured. Delivery fails so callers can recover. */
public class UnavailableMailClient implements MailClient {

    private static final Logger log = LoggerFactory.getLogger(UnavailableMailClient.class);

    @Override
    public void send(TransactionalEmail email) {
        log.warn("mail.unavailable reason=no-provider-configured subject={}", email.subject());
        throw new MailDeliveryException("Mail provider is not configured");
    }
}
