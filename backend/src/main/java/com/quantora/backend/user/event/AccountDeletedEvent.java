package com.quantora.backend.user.event;

/**
 * Published inside the account-deletion transaction. Each module that owns user data deletes
 * it in a synchronous listener, so the whole deletion commits or rolls back together.
 * Listeners declare {@code @Transactional(propagation = MANDATORY)} to fail loudly if this is
 * ever published outside a transaction.
 */
public record AccountDeletedEvent(Long userId) {
}
