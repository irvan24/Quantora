package com.quantora.backend.migration;

import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.conversation.service.GenerationTransactions;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.learn.LearnProgressController;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs every Flyway migration on an empty PostgreSQL (the version docker-compose uses), then
 * starts the application with {@code ddl-auto: validate}, as production does. A migration that
 * fails, or that no longer matches the JPA entities, fails this test and therefore CI.
 * Requires Docker, like local development (see CLAUDE.md for Colima). Skip it locally with
 * {@code -DexcludedGroups=postgres}; CI always runs it.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.flyway.connect-retries=10"
})
@ActiveProfiles("test")
@Testcontainers
@Tag("postgres")
class FlywayMigrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @Autowired
    private Flyway flyway;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LearnProgressController learnProgress;
    @Autowired private ConversationService conversations;
    @Autowired private UserRepository users;
    @Autowired private GenerationTransactions generations;

    @Test
    void everyMigrationAppliesFromScratchAndMatchesTheEntities() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(flyway.info().pending()).isEmpty();
        assertThat(applied).isNotEmpty();
        assertThat(Arrays.stream(applied).allMatch(info -> info.getState().isApplied() && !info.getState().isFailed())).isTrue();
        assertThat(flyway.info().current().getVersion().getVersion())
                .isEqualTo(Arrays.stream(flyway.info().all()).reduce((first, last) -> last).orElseThrow().getVersion().getVersion());
    }

    @Test
    void lessonProgressIsPrivateAndCompletionSurvivesLaterCheckpoints() {
        Long owner = createUser();
        Long other = createUser();
        String lesson = "foundations-001";
        assertThat(learnProgress.list(owner)).isEmpty();

        var checkpoint = learnProgress.save(owner, new LearnProgressController.Update(lesson, 35, false));
        assertThat(checkpoint.position()).isEqualTo(35);
        assertThat(checkpoint.completed()).isFalse();
        assertThat(learnProgress.list(other)).isEmpty();

        learnProgress.save(owner, new LearnProgressController.Update(lesson, 100, true));
        learnProgress.save(owner, new LearnProgressController.Update(lesson, 65, false));
        assertThat(learnProgress.list(owner)).singleElement().satisfies(progress -> {
            assertThat(progress.completed()).isTrue();
            assertThat(progress.position()).isEqualTo(65);
        });
    }

    @Test
    void conversationMigrationEnforcesMessageConstraintsAndCascades() {
        Long owner = createUser();
        UUID id = conversations.create(owner, new ConversationTitleRequest("Research")).id();
        UUID clientMessageId = UUID.randomUUID();
        UUID message = conversations.appendUserMessage(owner, id, "Question", clientMessageId).id();

        assertThatThrownBy(() -> insertMessage(id, "USER", "Duplicate order", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uk_conversation_messages_sequence");
        assertThatThrownBy(() -> insertMessage(id, "USER", "Duplicate client ID", 2, clientMessageId))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uk_conversation_messages_client_id");
        assertThatThrownBy(() -> insertMessage(id, "SYSTEM", "Wrong role", 2, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_conversation_messages_role");
        assertThatThrownBy(() -> insertMessage(id, "ASSISTANT", "Reply", 2, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_conversation_messages_client_role");
        assertThatThrownBy(() -> insertMessage(id, "USER", "Question", 0, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_conversation_messages_sequence");
        assertThatThrownBy(() -> insertMessage(id, "USER", " \t\n ", 2, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_conversation_messages_content");
        assertThatThrownBy(() -> insertMessage(UUID.randomUUID(), "USER", "Missing parent", 1, null))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.queryForObject("select count(*) from conversation_messages where id = ?", Long.class, message))
                .isEqualTo(1L);
        conversations.delete(owner, id);
        assertThat(jdbc.queryForObject("select count(*) from conversation_messages where conversation_id = ?", Long.class, id))
                .isZero();
    }

    @Test
    void concurrentSubmissionsShareAnIdempotentMessageAndKeepSequenceUnique() throws Exception {
        Long owner = createUser();
        UUID id = conversations.create(owner, new ConversationTitleRequest("Concurrent")).id();
        UUID retryKey = UUID.randomUUID();
        UUID separateKey = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var first = executor.submit(() -> appendAfter(start, owner, id, retryKey, "Repeated"));
            var retry = executor.submit(() -> appendAfter(start, owner, id, retryKey, "Repeated"));
            var separate = executor.submit(() -> appendAfter(start, owner, id, separateKey, "Separate"));
            start.countDown();

            assertThat(first.get(15, TimeUnit.SECONDS).id()).isEqualTo(retry.get(15, TimeUnit.SECONDS).id());
            assertThat(separate.get(15, TimeUnit.SECONDS).id()).isNotEqualTo(first.get().id());
        }
        assertThat(jdbc.queryForList("""
                select sequence_number from conversation_messages where conversation_id = ? order by sequence_number
                """, Long.class, id)).containsExactly(1L, 2L);
        assertThat(conversations.get(owner, id).updatedAt()).isAfterOrEqualTo(conversations.get(owner, id).createdAt());
    }

    @Test
    void submissionUniquenessAndCascadesHoldInPostgres() {
        Long owner = createUser();
        UUID key = UUID.randomUUID();
        var request = new SubmitMessageRequest(null, key, "Question");
        var generation = generations.begin(owner, request);
        assertThatThrownBy(() -> generations.begin(owner, request)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> generations.begin(owner,
                new SubmitMessageRequest(generation.conversationId(), UUID.randomUUID(), "Another")))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into conversation_submissions
                (id, user_id, conversation_id, client_message_id, user_message_id, started_conversation,
                 status, attempt_id, lease_until)
                values (?, ?, ?, ?, ?, false, 'RUNNING', ?, current_timestamp)
                """, UUID.randomUUID(), owner, generation.conversationId(), UUID.randomUUID(),
                generation.userMessageId(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uk_conversation_submissions_running");

        UUID assistant = generations.complete(owner, generation, "Completed answer");
        assertThat(generations.begin(owner, request).assistantMessageId()).isEqualTo(assistant);
        conversations.delete(owner, generation.conversationId());
        assertThat(jdbc.queryForObject("select count(*) from conversation_submissions where id = ?",
                Long.class, generation.submissionId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from conversation_messages where conversation_id = ?",
                Long.class, generation.conversationId())).isZero();
    }

    private MessageResponse appendAfter(CountDownLatch start, Long owner, UUID id, UUID key, String content)
            throws InterruptedException {
        start.await();
        return conversations.appendUserMessage(owner, id, content, key);
    }

    private Long createUser() {
        return users.save(User.builder()
                .email(UUID.randomUUID() + "@quantora.test")
                .password("unused-test-hash")
                .role(Role.USER)
                .build()).getId();
    }

    private void insertMessage(UUID conversationId, String role, String content, long sequence, UUID clientMessageId) {
        jdbc.update("""
                insert into conversation_messages
                (id, conversation_id, role, content, created_at, sequence_number, client_message_id)
                values (?, ?, ?, ?, current_timestamp, ?, ?)
                """, UUID.randomUUID(), conversationId, role, content, sequence, clientMessageId);
    }
}
