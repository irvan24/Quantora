package com.quantora.backend.mail.resend;

import com.quantora.backend.mail.MailClient;
import com.quantora.backend.mail.MailDeliveryException;
import com.quantora.backend.mail.TransactionalEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends transactional email through the Resend API. Keep Resend request/response shapes inside
 * this package. Failures are logged without the recipient address, token, or API key.
 */
public class ResendMailClient implements MailClient {

    private static final Logger log = LoggerFactory.getLogger(ResendMailClient.class);

    private final RestClient restClient;
    private final String apiKey;
    private final String from;

    public ResendMailClient(RestClient restClient, String apiKey, String fromEmail, String fromName) {
        this.restClient = restClient;
        this.apiKey = apiKey;
        this.from = formatFrom(fromName, fromEmail);
    }

    @Override
    public void send(TransactionalEmail email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", from);
        body.put("to", List.of(email.to()));
        body.put("subject", email.subject());
        body.put("html", email.html());
        body.put("text", email.text());
        try {
            restClient.post()
                    .uri("/emails")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("mail.sent subject={}", email.subject());
        } catch (RestClientException ex) {
            log.warn("mail.failed subject={}", email.subject());
            throw new MailDeliveryException("Unable to send email", ex);
        }
    }

    static String formatFrom(String fromName, String fromEmail) {
        if (fromName == null || fromName.isBlank()) {
            return fromEmail;
        }
        return fromName.trim() + " <" + fromEmail.trim() + ">";
    }
}
