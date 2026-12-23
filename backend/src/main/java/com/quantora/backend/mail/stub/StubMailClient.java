package com.quantora.backend.mail.stub;

import com.quantora.backend.mail.MailClient;
import com.quantora.backend.mail.MailDeliveryException;
import com.quantora.backend.mail.TransactionalEmail;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Test-only fixture: records what would have been sent instead of calling a real provider. */
public class StubMailClient implements MailClient {

    public record SentMail(String to, String subject, String actionUrl, String text) {
        public String resetUrl() {
            return actionUrl;
        }
    }

    private final List<SentMail> sent = new CopyOnWriteArrayList<>();
    private final AtomicBoolean failNext = new AtomicBoolean(false);

    @Override
    public void send(TransactionalEmail email) {
        if (failNext.compareAndSet(true, false)) {
            throw new MailDeliveryException("Simulated mail delivery failure");
        }
        sent.add(new SentMail(email.to(), email.subject(), email.actionUrl(), email.text()));
    }

    public List<SentMail> sent() {
        return List.copyOf(sent);
    }

    public SentMail lastTo(String email) {
        for (int i = sent.size() - 1; i >= 0; i--) {
            SentMail mail = sent.get(i);
            if (mail.to().equalsIgnoreCase(email)) {
                return mail;
            }
        }
        return null;
    }

    public void failNext() {
        failNext.set(true);
    }

    /** Spring wires this as a singleton, so tests that assert on {@link #sent()} must reset it first. */
    public void clear() {
        sent.clear();
        failNext.set(false);
    }
}
