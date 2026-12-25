package com.quantora.backend.migration;

import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.conversation.service.GenerationTransactions;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.rag.RagIndexController;
import com.quantora.backend.rag.RagIndexService;
import com.quantora.backend.rag.RagRetrievalService;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.ArrayNode;
import org.assertj.core.data.Offset;
import org.testcontainers.utility.DockerImageName;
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
import java.util.List;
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
        "spring.flyway.connect-retries=10",
        "spring.jpa.defer-datasource-initialization=false",
        "spring.sql.init.mode=never"
})
@ActiveProfiles("test")
@Testcontainers
@Tag("postgres")
class FlywayMigrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:0.8.2-pg17-trixie").asCompatibleSubstituteFor("postgres"));

    @Autowired
    private Flyway flyway;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private RagIndexService rag;
    @Autowired private RagRetrievalService retrieval;
    @Autowired private ObjectMapper json;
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
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.columns where table_name = 'users' and column_name in ('email_verified', 'email_verified_at', 'auth_version', 'anonymous', 'last_seen_at', 'demo_ip')",
                Integer.class
        )).isEqualTo(6);
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name in ('demo_quota_counters', 'demo_quota_ledger')",
                Integer.class
        )).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name = 'email_verification_tokens'",
                Integer.class
        )).isEqualTo(1);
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
                .isInstanceOf(TooManyRequestsException.class);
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

    @Test
    void persistsVersionedVectorsIdempotentlyWithOwnerIsolation() throws Exception {
        Long owner = createUser();
        Long another = createUser();
        var request = vectorBatch(owner, "revision-one");
        var first = rag.index(request);
        assertThat(first.chunksInserted()).isEqualTo(1);
        assertThat(first.embeddingsInserted()).isEqualTo(1);
        assertThat(rag.index(request)).isEqualTo(new RagIndexService.Receipt(first.documentKey(), 0, 0));
        ((ObjectNode) request.get("document")).put("ingested_at", "2026-12-15T12:00:00Z");
        assertThat(rag.index(request)).isEqualTo(new RagIndexService.Receipt(first.documentKey(), 0, 0));
        var revision = rag.index(vectorBatch(owner, "revision-two"));
        assertThat(revision).isEqualTo(new RagIndexService.Receipt(first.documentKey(), 0, 1));
        var separate = rag.index(vectorBatch(another, "revision-one"));
        assertThat(separate.documentKey()).isNotEqualTo(first.documentKey());
        assertThat(jdbc.queryForObject("""
                SELECT min(vector_dims(e.embedding)) FROM rag_chunk_embeddings e
                JOIN rag_document_chunks c ON c.id = e.chunk_id WHERE c.document_id = ?
                """, Integer.class, first.documentKey())).isEqualTo(1024);
        jdbc.update("UPDATE users SET deleted_at = current_timestamp WHERE id = ?", owner);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rag_documents WHERE id = ?",
                Integer.class, first.documentKey())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rag_documents WHERE id = ?",
                Integer.class, separate.documentKey())).isEqualTo(1);
    }

    @Test
    void rejectsInvalidInputsAndRollsBackConflictingBatches() throws Exception {
        Long owner = createUser();
        var first = vectorBatch(owner, "revision-one");
        var saved = rag.index(first);
        var invalid = vectorBatch(owner, "revision-two");
        var entries = (ArrayNode) invalid.get("chunks");
        var second = entries.get(0).deepCopy();
        ((ObjectNode) second.get("chunk")).put("id", "f".repeat(64));
        entries.add(second); // Same ordinal with a conflicting chunk identifier.
        assertThatThrownBy(() -> rag.index(invalid)).isInstanceOf(ConflictException.class);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM rag_chunk_embeddings e JOIN rag_document_chunks c ON c.id=e.chunk_id
                WHERE c.document_id = ? AND e.model_revision = 'revision-two'
                """, Integer.class, saved.documentKey())).isZero();

        var changed = vectorBatch(owner, "revision-one");
        ((ArrayNode) changed.path("chunks").get(0).get("vector")).set(0, json.valueToTree(0.5));
        assertThatThrownBy(() -> rag.index(changed)).isInstanceOf(ConflictException.class);
        ((ArrayNode) changed.path("chunks").get(0).get("vector")).remove(0);
        assertThatThrownBy(() -> rag.index(changed)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> rag.index(vectorBatch(owner, ""))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> rag.index(vectorBatch(owner, "r").putNull("owner_id")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void indexingRequiresDedicatedServiceKeyAndPublishedNonFixtureLearn() throws Exception {
        Long owner = createUser();
        String key = "test-only-rag-storage-service-secret";
        var controller = new RagIndexController(rag, key);
        var body = vectorBatch(owner, "revision");
        assertThat(controller.index(null, body).getStatusCode().value()).isEqualTo(403);
        assertThat(controller.index("browser-credential", body).getStatusCode().value()).isEqualTo(403);
        assertThat(new RagIndexController(rag, "").index(key, body).getStatusCode().value()).isEqualTo(403);
        assertThat(controller.index(key, body).getStatusCode().value()).isEqualTo(200);

        body.putNull("owner_id");
        var document = (ObjectNode) body.get("document");
        document.putNull("canonical_url");
        ((ObjectNode) document.get("origin")).put("source_id", "sapios-learn").put("format", "learn");
        var learn = document.putObject("learn").put("version", 1).put("publication_status", "published")
                .put("approval_status", "approved").put("fixture", true).put("subject", "s").put("module", "m").put("lesson", "l");
        ((ObjectNode) body.get("chunks").get(0).get("chunk")).put("source_id", "sapios-learn").putNull("canonical_url");
        assertThatThrownBy(() -> controller.index(key, body)).isInstanceOf(BadRequestException.class);
        learn.put("fixture", false).put("publication_status", "draft");
        assertThatThrownBy(() -> controller.index(key, body)).isInstanceOf(BadRequestException.class);
        learn.put("publication_status", "published");
        assertThat(controller.index(key, body).getStatusCode().value()).isEqualTo(200);

        var publicFiling = publicSecBatch("8", "9", "AAPL", "10-K");
        assertThat(controller.index(key, publicFiling).getStatusCode().value()).isEqualTo(200);
        var incomplete = publicSecBatch("a", "b", "MSFT", "10-K");
        ((ObjectNode) incomplete.path("document").path("origin")).remove("accession");
        assertThatThrownBy(() -> controller.index(key, incomplete)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void publicDemoSearchReadsSharedSecFilingsAndHidesLearnAndPrivateDocuments() {
        Long owner = createUser();
        var privateFiling = retrievalBatch(owner, "c", "d");
        var publicLearn = retrievalBatch(null, "3", "4");
        var apple = publicSecBatch("0", "8", "AAPL", "10-K");
        ((ObjectNode) apple.path("chunks").get(0).path("chunk"))
                .put("text", "Apple net sales increased")
                .put("content_hash", sha256("Apple net sales increased"));
        var microsoft = publicSecBatch("9", "a", "MSFT", "10-K");
        ((ObjectNode) microsoft.path("document").path("origin")).put("fiscal_year", 2025);
        ((ObjectNode) microsoft.path("chunks").get(0).path("chunk"))
                .put("text", "Microsoft cloud revenue increased")
                .put("content_hash", sha256("Microsoft cloud revenue increased"));
        setVector((ArrayNode) microsoft.path("chunks").get(0).path("vector"), 0.6, 0.8);
        for (var batch : List.of(privateFiling, publicLearn, apple, microsoft)) rag.index(batch);
        for (var batch : List.of(privateFiling, publicLearn, apple, microsoft)) {
            retrieval.activate(activation(batch, 1));
        }

        var publicSearch = searchRequest(apple).putNull("owner_id").put("mode", "hybrid")
                .put("query", "ventes nettes Apple");
        var publicHits = retrieval.search(publicSearch);
        assertThat(publicHits).extracting(RagRetrievalService.Hit::content)
                .containsExactlyInAnyOrder("Apple net sales increased", "Microsoft cloud revenue increased");
        publicSearch.putObject("filters").put("ticker", "aapl").put("filing_form", "10-K").put("fiscal_year", "2026");
        assertThat(retrieval.search(publicSearch)).extracting(RagRetrievalService.Hit::content)
                .containsExactly("Apple net sales increased");
        ((ObjectNode) publicSearch.path("filters")).put("ticker", "MSFT").put("fiscal_year", "2025");
        assertThat(retrieval.search(publicSearch)).extracting(RagRetrievalService.Hit::content)
                .containsExactly("Microsoft cloud revenue increased");

        var ownerSearch = searchRequest(privateFiling).put("owner_id", owner);
        assertThat(retrieval.search(ownerSearch)).extracting(hit -> hit.provenance().documentVersion())
                .contains("d".repeat(64), "4".repeat(64), "8".repeat(64), "a".repeat(64));
        ownerSearch.put("owner_id", createUser());
        assertThat(retrieval.search(ownerSearch)).extracting(hit -> hit.provenance().documentVersion())
                .doesNotContain("d".repeat(64));

        var newerApple = publicSecBatch("7", "b", "AAPL", "10-K");
        rag.index(newerApple);
        retrieval.activate(activation(newerApple, 1));
        publicSearch.remove("filters");
        ((ObjectNode) publicSearch.putObject("filters")).put("ticker", "AAPL");
        assertThat(retrieval.search(publicSearch)).extracting(hit -> hit.provenance().documentVersion())
                .containsExactly("b".repeat(64));
    }

    @Test
    void retrievalRanksCompatibleChunksAndFiltersBeforeApplyingTopK() {
        Long owner = createUser();
        var batch = retrievalBatch(owner, "b", "c");
        var chunks = (ArrayNode) batch.path("chunks");
        var second = chunks.get(0).<ObjectNode>deepCopy();
        ((ObjectNode) second.path("chunk")).put("id", "d".repeat(64)).put("index", 1).put("kind", "list");
        setVector((ArrayNode) second.path("vector"), 0.6, 0.8);
        chunks.add(second);
        rag.index(batch);
        var search = searchRequest(batch);
        search.putObject("filters").put("document_id", "b".repeat(64));
        assertThat(retrieval.search(search)).isEmpty();
        retrieval.activate(activation(batch, 2));
        var hits = retrieval.search(search);
        assertThat(hits).extracting(RagRetrievalService.Hit::similarity)
                .satisfiesExactly(score -> assertThat(score).isCloseTo(1.0, Offset.offset(1e-6)),
                        score -> assertThat(score).isCloseTo(0.6, Offset.offset(1e-6)));
        assertThat(hits.getFirst().content()).isEqualTo("abc");
        assertThat(hits.getFirst().provenance().document().path("canonical_url").asString())
                .isEqualTo("https://www.sec.gov/Archives/test.htm");
        assertThat(retrieval.search(search.put("top_k", 1))).containsExactly(hits.getFirst());
        var incompleteIdentity = batch.deepCopy();
        ((ObjectNode) incompleteIdentity.path("embedding")).put("model_revision", "partially-embedded");
        ((ArrayNode) incompleteIdentity.path("chunks")).remove(1);
        rag.index(incompleteIdentity);
        var alternateSearch = searchRequest(incompleteIdentity);
        alternateSearch.set("filters", search.path("filters"));
        assertThat(retrieval.search(alternateSearch)).isEmpty();
        search.putObject("filters").put("source_id", "sec-edgar").put("kind", "list");
        assertThat(retrieval.search(search)).containsExactly(hits.get(1));
        ((ObjectNode) search.path("filters")).put("format", "pdf");
        assertThat(retrieval.search(search)).isEmpty();
        search.remove("filters");
        setVector((ArrayNode) search.path("vector"), 0, 0);
        assertThatThrownBy(() -> retrieval.search(search)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void retrievalIsolatesOwnersAndUsesOnlyCompleteActiveVersionsAndExactEmbeddingIdentity() {
        Long owner = createUser();
        Long other = createUser();
        var old = retrievalBatch(owner, "e", "f");
        var next = retrievalBatch(owner, "e", "1");
        var privateOther = retrievalBatch(other, "e", "2");
        var publicLearn = retrievalBatch(null, "3", "4");
        for (var batch : List.of(old, next, privateOther, publicLearn)) rag.index(batch);
        for (var batch : List.of(old, privateOther, publicLearn)) retrieval.activate(activation(batch, 1));
        assertThatThrownBy(() -> retrieval.activate(activation(next, 2))).isInstanceOf(ConflictException.class);

        var search = searchRequest(old);
        assertThat(retrieval.search(search)).extracting(hit -> hit.provenance().documentVersion())
                .containsExactlyInAnyOrder("f".repeat(64), "4".repeat(64));
        assertThat(retrieval.search(search.put("owner_id", other))).extracting(hit -> hit.provenance().documentVersion())
                .containsExactlyInAnyOrder("2".repeat(64), "4".repeat(64));
        assertThat(retrieval.search(search.putNull("owner_id"))).isEmpty();

        retrieval.activate(activation(next, 1));
        search.put("owner_id", owner).putObject("filters").put("document_id", "e".repeat(64));
        assertThat(retrieval.search(search)).extracting(hit -> hit.provenance().documentVersion())
                .containsExactly("1".repeat(64));
        for (String field : List.of("provider", "model", "model_revision", "preprocessing_version")) {
            var incompatible = search.deepCopy();
            ((ObjectNode) incompatible.path("embedding")).put(field, "different");
            assertThat(retrieval.search(incompatible)).isEmpty();
        }
        ((ObjectNode) search.path("embedding")).put("dimensions", 768);
        assertThatThrownBy(() -> retrieval.search(search)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void retrievalFusesLexicalAndSemanticRanksWithinCompanyAndAccessScope() {
        Long owner = createUser();
        Long other = createUser();
        var batch = retrievalBatch(owner, "5", "6");
        ((ObjectNode) batch.path("document").path("origin")).put("company", "NVIDIA").put("ticker", "NVDA")
                .put("fiscal_year", 2026).put("filing_form", "10-K");
        var chunks = (ArrayNode) batch.path("chunks");
        var second = chunks.get(0).<ObjectNode>deepCopy();
        ((ObjectNode) second.path("chunk")).put("id", "7".repeat(64)).put("index", 1)
                .put("text", "backlog").put("content_hash", "4331397143a1a383e3af41a671844fb2c5f9b326f23a6be0bea8e4e4cfbfbd2a");
        setVector((ArrayNode) second.path("vector"), 0, 1);
        chunks.add(second);
        rag.index(batch);

        var search = searchRequest(batch).put("mode", "hybrid").put("query", "backlogs");
        search.putObject("filters").put("company", "nvidia").put("ticker", "nvda")
                .put("fiscal_year", "2026").put("filing_form", "10-K");
        assertThat(retrieval.search(search)).isEmpty();
        retrieval.activate(activation(batch, 2));
        var hits = retrieval.search(search);
        assertThat(hits).extracting(RagRetrievalService.Hit::content).containsExactly("backlog", "abc");
        assertThat(hits.getFirst().rrfScore()).isCloseTo(1.0 / 61 + 1.0 / 62, Offset.offset(1e-10));
        assertThat(hits.getFirst().similarity()).isCloseTo(0.0, Offset.offset(1e-10));
        assertThat(hits.getFirst().provenance().document().path("origin").path("ticker").asString())
                .isEqualTo("NVDA");
        assertThat(retrieval.search(search.put("query", "the"))).extracting(RagRetrievalService.Hit::content)
                .containsExactly("abc", "backlog");
        search.put("query", "backlogs").put("owner_id", other);
        assertThat(retrieval.search(search)).isEmpty();

        search.put("owner_id", owner);
        ((ObjectNode) search.path("embedding")).put("model_revision", "different");
        assertThat(retrieval.search(search)).isEmpty();
        ((ObjectNode) search.path("embedding")).put("model_revision", "retrieval-test-revision");
        var filters = (ObjectNode) search.path("filters");
        assertThat(retrieval.search(search)).hasSize(2);
        filters.put("fiscal_year", "2025");
        assertThat(retrieval.search(search)).isEmpty();
        filters.put("fiscal_year", "2026").put("filing_form", "10-Q");
        assertThat(retrieval.search(search)).isEmpty();
        filters.put("filing_form", "10-K");
        ((ObjectNode) search.path("filters")).put("ticker", "MSFT");
        assertThat(retrieval.search(search)).isEmpty();
    }

    private ObjectNode publicSecBatch(String id, String version, String ticker, String form) {
        var batch = retrievalBatch(1L, id, version);
        batch.putNull("owner_id");
        var origin = (ObjectNode) batch.path("document").path("origin");
        origin.put("company", ticker + " Inc.").put("ticker", ticker).put("cik", "320193")
                .put("accession", "000032019326000026").put("filing_form", form)
                .put("fiscal_year", 2026).put("fiscal_period", "2026-09-26")
                .put("publication_date", "2026-10-31");
        ((ObjectNode) batch.path("chunks").get(0).path("chunk")).put("id", version.repeat(64));
        return batch;
    }

    private static String sha256(String content) {
        try {
            return java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256")
                            .digest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private ObjectNode retrievalBatch(Long owner, String id, String version) {
        var batch = vectorBatch(owner, "retrieval-test-revision");
        var doc = (ObjectNode) batch.path("document");
        doc.put("id", id.repeat(64)).put("version", version.repeat(64));
        var chunk = (ObjectNode) batch.path("chunks").get(0).path("chunk");
        chunk.put("document_id", id.repeat(64)).put("document_version", version.repeat(64));
        if (owner == null) {
            doc.putNull("canonical_url");
            ((ObjectNode) doc.path("origin")).put("source_id", "sapios-learn").put("format", "learn");
            doc.putObject("learn").put("version", 1).put("publication_status", "published")
                    .put("approval_status", "approved").put("fixture", false)
                    .put("subject", "finance").put("module", "basics").put("lesson", "interest");
            chunk.put("source_id", "sapios-learn").putNull("canonical_url");
        }
        return batch;
    }

    private ObjectNode searchRequest(ObjectNode batch) {
        return json.createObjectNode().set("owner_id", batch.path("owner_id"))
                .set("embedding", batch.path("embedding").deepCopy())
                .set("vector", batch.path("chunks").get(0).path("vector").deepCopy());
    }

    private ObjectNode activation(ObjectNode batch, int count) {
        return json.createObjectNode().put("expected_chunk_count", count)
                .set("owner_id", batch.path("owner_id")).set("embedding", batch.path("embedding"))
                .set("document_id", batch.path("document").path("id"))
                .set("document_version", batch.path("document").path("version"));
    }

    private void setVector(ArrayNode vector, double x, double y) {
        vector.set(0, json.getNodeFactory().numberNode(x));
        vector.set(1, json.getNodeFactory().numberNode(y));
    }

    private ObjectNode vectorBatch(Long owner, String revision) {
        String hash = "a".repeat(64);
        String url = "https://www.sec.gov/Archives/test.htm";
        var body = json.createObjectNode().put("owner_id", owner).put("storage_authorized", true);
        var document = body.putObject("document").put("id", hash).put("version", hash)
                .put("content_hash", hash).put("raw_hash", hash).put("config_version", hash)
                .put("parser", "beautifulsoup").put("parser_version", "test").put("canonical_url", url);
        document.putObject("origin").put("source_id", "sec-edgar").put("title", "Test").put("format", "html").put("original_url", url);
        body.putObject("embedding").put("provider", "ollama").put("model", "qwen3-embedding:0.6b")
                .put("model_revision", revision).put("preprocessing_version", "test-v1").put("dimensions", 1024);
        var entry = body.putArray("chunks").addObject();
        entry.putObject("chunk").put("id", hash).put("document_id", hash).put("document_version", hash).put("index", 0)
                .put("text", "abc").put("token_count", 1).put("overlap_tokens", 0).put("kind", "text")
                .put("canonical_url", url).put("source_id", "sec-edgar")
                .put("content_hash", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        var vector = entry.putArray("vector");
        for (int i = 0; i < 1024; i++) vector.add(i == 0 ? 1.0 : 0.0);
        return body;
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
