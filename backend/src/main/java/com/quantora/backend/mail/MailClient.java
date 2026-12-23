package com.quantora.backend.mail;

/**
 * Vendor-agnostic mail port. Implementations throw {@link MailDeliveryException} on
 * delivery failure so callers can decide whether the user-facing response may change.
 */
public interface MailClient {

    void send(TransactionalEmail email);
}
