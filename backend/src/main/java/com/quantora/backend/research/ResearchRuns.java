package com.quantora.backend.research;

import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.conversation.dto.CitationMetadata;
import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.usage.UsageQuotaService;
import com.quantora.backend.user.service.ActiveUsers;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class ResearchRuns {
    public record Start(UUID conversationId, @NotNull UUID clientMessageId,
                        @NotBlank @Size(max = 4000) @Pattern(regexp = "[^\\x00]*") String content) {}
    record Run(UUID id, Long userId, UUID conversationId, UUID assistantMessageId, UUID clientMessageId, UUID attemptId, int attempts,
               boolean createdConversation, String question, String status, Instant deadline, Instant lease) {
        String visibleStatus() {
            if (("running".equals(status) || "interrupted".equals(status)) && !deadline.isAfter(Instant.now())) return "failed";
            return "running".equals(status) && !lease.isAfter(Instant.now()) ? "interrupted" : status;
        }
    }
    public record View(UUID id, UUID conversationId, UUID assistantMessageId, String status, boolean canResume) {}
    record Event(long id, String kind, JsonNode payload) {}
    record Claim(Run run, boolean launch) {}

    private static final String SELECT = """
            SELECT r.*, m.content AS question FROM research_runs r
              JOIN conversation_messages m ON m.id = r.user_message_id
              JOIN users u ON u.id = r.user_id AND u.deleted_at IS NULL
            """;
    private static final RowMapper<Run> RUN = (rs, row) -> new Run(
            rs.getObject("id", UUID.class), rs.getLong("user_id"), rs.getObject("conversation_id", UUID.class),
            rs.getObject("assistant_message_id", UUID.class), rs.getObject("client_message_id", UUID.class),
            rs.getObject("attempt_id", UUID.class),
            rs.getInt("attempt_count"), rs.getBoolean("created_conversation"), rs.getString("question"),
            rs.getString("status"), rs.getObject("deadline", OffsetDateTime.class).toInstant(),
            rs.getObject("lease_until", OffsetDateTime.class).toInstant());

    private final ActiveUsers users;
    private final ConversationService conversations;
    private final ConversationRepository conversationRepository;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final int seconds;
    private final UsageQuotaService quotas;

    public ResearchRuns(ActiveUsers users, ConversationService conversations, ConversationRepository conversationRepository,
                        JdbcTemplate db, ObjectMapper json, UsageQuotaService quotas,
                        @Value("${SAPIO_DEEP_RESEARCH_MAX_SECONDS:150}") int seconds) {
        this.users = users;
        this.conversations = conversations;
        this.conversationRepository = conversationRepository;
        this.db = db;
        this.json = json;
        this.quotas = quotas;
        this.seconds = Math.clamp(seconds, 15, 240);
    }

    public record Usage(int limit, int used, int remaining, Instant nextSlotAt) {}
    public record Prior(UUID conversationId, UUID answerId, String question, String status) {}

    @Transactional(readOnly = true)
    public Usage usage(Long owner) {
        var meter = quotas.snapshot(owner).deepResearch();
        return new Usage(meter.limit(), meter.used(), meter.remaining(), meter.remaining() == 0 ? meter.resetsAt() : null);
    }

    @Transactional(readOnly = true)
    public List<Prior> history(Long owner, String topic) {
        users.require(owner);
        return db.query(SELECT + """
                 JOIN conversations c ON c.id=r.conversation_id AND c.user_id=r.user_id
                 WHERE r.user_id=? AND m.conversation_id=r.conversation_id AND lower(m.content) LIKE ?
                 ORDER BY r.created_at DESC LIMIT 4
                """, RUN, owner, "%" + topic.toLowerCase(java.util.Locale.ROOT) + "%").stream()
                .map(r -> new Prior(r.conversationId(), r.assistantMessageId(), r.question(), r.visibleStatus())).toList();
    }

    @Transactional
    public Claim start(Long owner, Start request) {
        users.requireForUpdate(owner);
        var previous = db.query(SELECT + " WHERE r.user_id=? AND r.client_message_id=?", RUN, owner,
                                request.clientMessageId()).stream().findFirst();
        if (previous.isPresent()) {
            Run run = previous.get();
            if (!run.question().equals(request.content()) || (request.conversationId() == null
                    ? !run.createdConversation() : !Objects.equals(run.conversationId(), request.conversationId()))) {
                throw new ConflictException("Client message ID already used for a different research request");
            }
            return new Claim(run, false);
        }
        noActive(owner);
        quotas.consumeResearch(owner, request.clientMessageId().toString());
        quotas.acquireSlot(owner, "research:" + request.clientMessageId(), Instant.now().plusSeconds(seconds + 15));
        UUID conversation = request.conversationId();
        if (conversation == null) {
            String title = request.content().strip().replaceAll("\\s+", " ");
            int end = title.offsetByCodePoints(0, Math.min(75, title.codePointCount(0, title.length())));
            conversation = conversations.create(owner, new ConversationTitleRequest(title.substring(0, end))).id();
        }
        UUID message = conversations.appendUserMessage(owner, conversation, request.content(), request.clientMessageId()).id();
        UUID id = UUID.randomUUID();
        UUID attempt = UUID.randomUUID();
        Instant now = Instant.now();
        db.update("""
                INSERT INTO research_runs(id,user_id,conversation_id,user_message_id,client_message_id,created_conversation,
                                          status,attempt_id,attempt_count,created_at,updated_at,deadline,lease_until)
                VALUES (?,?,?,?,?,?,'running',?,1,?,?,?,?)
                """, id, owner, conversation, message, request.clientMessageId(), request.conversationId() == null,
                  attempt, dbTime(now), dbTime(now), dbTime(now.plusSeconds(seconds)), dbTime(now.plusSeconds(18)));
        db.update("DELETE FROM research_starts WHERE user_id=? AND started_at<?", owner, dbTime(now.minusSeconds(86_400)));
        db.update("INSERT INTO research_starts(run_id,user_id,started_at) VALUES (?,?,?)", id, owner, dbTime(now));
        append(id, "accepted", Map.of("version", 1, "runId", id, "conversationId", conversation));
        return new Claim(owned(owner, id), true);
    }

    @Transactional
    public Claim resume(Long owner, UUID id) {
        users.requireForUpdate(owner);
        Run run = owned(owner, id);
        if (!"interrupted".equals(run.visibleStatus()) || run.attempts() >= 3) {
            return new Claim(run, false);
        }
        noActive(owner);
        String holder = "research:" + run.clientMessageId();
        quotas.acquireSlot(owner, holder, Instant.now().plusSeconds(seconds + 15));
        Instant now = Instant.now();
        UUID attempt = UUID.randomUUID();
        int updated = db.update("""
                UPDATE research_runs SET status='running', attempt_id=?, attempt_count=attempt_count+1, lease_until=?, updated_at=?
                WHERE id=? AND user_id=? AND attempt_id=? AND status IN ('interrupted','running') AND deadline>?
                      AND (status='interrupted' OR lease_until<=?)
                """, attempt, dbTime(now.plusSeconds(18)), dbTime(now), id, owner, run.attemptId(), dbTime(now), dbTime(now));
        if (updated == 1) {
            append(id, "progress", Map.of("version", 1, "runId", id, "phase", "recovery"));
        } else {
            quotas.releaseSlot(owner, holder);
        }
        return new Claim(owned(owner, id), updated == 1);
    }

    Run owned(Long owner, UUID id) {
        return db.query(SELECT + " WHERE r.user_id=? AND r.id=?", RUN, owner, id).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Research run not found"));
    }

    View latest(Long owner, UUID conversation) {
        conversations.get(owner, conversation);
        return db.query(SELECT + " WHERE r.user_id=? AND r.conversation_id=? ORDER BY r.created_at DESC LIMIT 1",
                        RUN, owner, conversation).stream().findFirst().map(ResearchRuns::view).orElse(null);
    }

    static View view(Run run) {
        String status = run.visibleStatus();
        return new View(run.id(), run.conversationId(), run.assistantMessageId(), status,
                        "interrupted".equals(status) && run.attempts() < 3);
    }

    private void noActive(Long owner) {
        Instant now = Instant.now();
        var count = db.queryForObject("""
                SELECT count(*) FROM research_runs WHERE user_id=? AND status='running' AND deadline>? AND lease_until>?
                """, Long.class, owner, dbTime(now), dbTime(now));
        if (count != null && count > 0) throw new ConflictException("A research run is already active");
    }

    boolean heartbeat(Run run) {
        Instant now = Instant.now();
        return db.update("""
                UPDATE research_runs SET lease_until=?, updated_at=? WHERE id=? AND attempt_id=?
                       AND status='running' AND deadline>? AND lease_until>?
                """, dbTime(now.plusSeconds(18)), dbTime(now), run.id(), run.attemptId(), dbTime(now), dbTime(now)) == 1;
    }

    @Transactional
    public void progress(Run run, String kind, JsonNode event) {
        if (!run.id().toString().equals(event.path("runId").asString(""))) {
            throw new BadRequestException("Research event does not match the run");
        }
        if (heartbeat(run)) {
            var count = db.queryForObject("SELECT count(*) FROM research_events WHERE run_id=?", Long.class, run.id());
            if (count != null && count < 150) append(run.id(), kind, event);
        }
    }

    @Transactional
    public boolean complete(Run run, String status, String report, JsonNode citations) {
        if (report.isBlank() || report.length() > 8000 || !CitationMetadata.matchesAnswer(report, citations)
                || ("completed".equals(status) && citations == null)) {
            throw new BadRequestException("Research report did not satisfy the citation contract");
        }
        conversationRepository.findForUpdateByIdAndUserId(run.conversationId(), run.userId())
                .orElseThrow(() -> new NotFoundException("Conversation not found"));
        if (!heartbeat(run)) {
            return false;
        }
        UUID message = conversations.appendAssistantMessage(run.userId(), run.conversationId(), report, null,
                                                            citations == null ? null : citations.toString()).id();
        db.update("UPDATE research_runs SET status=?, assistant_message_id=?, updated_at=? WHERE id=?",
                  status, message, dbTime(Instant.now()), run.id());
        append(run.id(), "done", Map.of("version", 1, "runId", run.id(), "status", status,
                                        "assistantMessageId", message, "conversationId", run.conversationId()));
        quotas.releaseSlot(run.userId(), "research:" + run.clientMessageId());
        return true;
    }

    @Transactional
    public View cancel(Long owner, UUID id) {
        owned(owner, id);
        int updated = db.update("""
                UPDATE research_runs SET status='cancelled', updated_at=?
                WHERE id=? AND user_id=? AND status IN ('running','interrupted')
                """, dbTime(Instant.now()), id, owner);
        if (updated == 1) {
            append(id, "cancelled", Map.of("version", 1, "runId", id, "status", "cancelled"));
            quotas.releaseSlot(owner, "research:" + owned(owner, id).clientMessageId());
        }
        return view(owned(owner, id));
    }

    @Transactional
    public void stop(Run run, boolean recoverable) {
        boolean retry = recoverable && run.attempts() < 3 && run.deadline().isAfter(Instant.now());
        String status = retry ? "interrupted" : "failed";
        int updated = db.update("""
                UPDATE research_runs SET status=?, updated_at=? WHERE id=? AND attempt_id=? AND status='running'
                """, status, dbTime(Instant.now()), run.id(), run.attemptId());
        if (updated == 1) {
            append(run.id(), "error", Map.of("version", 1, "runId", run.id(), "status", status));
            quotas.releaseSlot(run.userId(), "research:" + run.clientMessageId());
        }
    }

    List<Event> after(Long owner, UUID id, long cursor) {
        owned(owner, id);
        return db.query("""
                SELECT id,kind,payload FROM research_events WHERE run_id=? AND id>? ORDER BY id LIMIT 200
                """, (rs, row) -> new Event(rs.getLong("id"), rs.getString("kind"), json.readTree(rs.getString("payload"))),
                        id, cursor);
    }

    private void append(UUID id, String kind, Object payload) {
        db.update("INSERT INTO research_events(run_id,kind,payload) VALUES (?,?,CAST(? AS jsonb))",
                  id, kind, json.writeValueAsString(payload));
    }

    private static OffsetDateTime dbTime(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
