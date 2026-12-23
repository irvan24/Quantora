package com.quantora.backend.conversation.service;

import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.conversation.dto.EvidenceCounts;
import com.quantora.backend.conversation.dto.EvidenceResponse;
import com.quantora.backend.conversation.entity.Message;
import com.quantora.backend.conversation.entity.MessageEvidence;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.conversation.repository.MessageEvidenceRepository;
import com.quantora.backend.conversation.repository.MessageRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ConversationEvidenceService {

    private final MessageEvidenceRepository evidence;
    private final MessageRepository messages;
    private final ConversationRepository conversations;
    private final JdbcTemplate jdbc;

    public ConversationEvidenceService(MessageEvidenceRepository evidence, MessageRepository messages,
                                       ConversationRepository conversations, JdbcTemplate jdbc) {
        this.evidence = evidence;
        this.messages = messages;
        this.conversations = conversations;
        this.jdbc = jdbc;
    }

    public record Counts(int passages, int documents) {
        public EvidenceCounts asDto() {
            return new EvidenceCounts(passages, documents);
        }
    }

    @Transactional
    public void persist(Message message, JsonNode payload) {
        if (payload == null || payload.isNull() || payload.isEmpty()) return;
        short ordinal = 1;
        for (var item : payload) {
            boolean allowed = item.path("snapshotAllowed").asBoolean(false);
            evidence.save(new MessageEvidence(message, ordinal++, item.path("role").asString(),
                    item.path("evidenceId").asString(),
                    item.has("citationNumber") ? Short.valueOf((short) item.path("citationNumber").asInt()) : null,
                    item.path("sourceId").asString(), item.path("sourceName").asString(),
                    item.path("provider").asString(), item.path("type").asString(), item.path("title").asString(),
                    text(item, "url"), text(item, "ticker"), text(item, "company"), text(item, "section"),
                    item.has("page") ? item.path("page").asInt() : null,
                    item.has("publicationDate") ? LocalDate.parse(item.path("publicationDate").asString()) : null,
                    text(item, "fiscalPeriod"), text(item, "documentIdentifier"), text(item, "chunkId"),
                    text(item, "documentVersion"), allowed ? text(item, "snapshot") : null, allowed,
                    text(item, "relevance"),
                    item.has("retrievalScore") ? item.path("retrievalScore").asDouble() : null,
                    item.has("rerankScore") ? item.path("rerankScore").asDouble() : null));
        }
    }

    @Transactional(readOnly = true)
    public List<EvidenceResponse> list(Long userId, UUID conversationId, UUID messageId) {
        conversations.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));
        messages.findByIdAndConversationIdAndConversationUserId(messageId, conversationId, userId)
                .orElseThrow(() -> new NotFoundException("Message not found"));
        var rows = evidence.findByMessage_IdAndMessage_Conversation_IdAndMessage_Conversation_UserIdOrderByOrdinal(
                messageId, conversationId, userId);
        var result = new ArrayList<EvidenceResponse>(rows.size());
        for (var row : rows) {
            result.add(EvidenceResponse.from(row, passage(userId, row)));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Map<UUID, Counts> counts(Collection<UUID> messageIds) {
        var out = new HashMap<UUID, Counts>();
        if (messageIds.isEmpty()) return out;
        for (Object[] row : evidence.countsByMessageIds(messageIds)) {
            out.put((UUID) row[0], new Counts(((Number) row[1]).intValue(), ((Number) row[2]).intValue()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> prior(Long userId, UUID messageId) {
        var rows = evidence.findByMessage_IdAndMessage_Conversation_UserIdOrderByOrdinal(messageId, userId);
        var selected = new ArrayList<Map<String, Object>>();
        for (var row : rows) {
            if (!row.getRole().equals("cited") && !row.getRole().equals("in_context")) continue;
            if (selected.size() >= 8) break;
            var item = new LinkedHashMap<String, Object>();
            item.put("evidenceId", row.getEvidenceId());
            item.put("role", row.getRole());
            if (row.getCitationNumber() != null) item.put("citationNumber", row.getCitationNumber());
            item.put("sourceId", row.getSourceId());
            item.put("sourceName", row.getSourceName());
            item.put("provider", row.getProvider());
            item.put("type", row.getType());
            item.put("title", row.getTitle());
            if (row.getUrl() != null) item.put("url", row.getUrl());
            if (row.getSection() != null) item.put("section", row.getSection());
            if (row.getDocumentIdentifier() != null) item.put("documentIdentifier", row.getDocumentIdentifier());
            String text = passage(userId, row);
            if (text != null) item.put("snapshot", text.length() > 400 ? text.substring(0, 400) : text);
            selected.add(item);
        }
        return selected;
    }

    private String passage(Long userId, MessageEvidence row) {
        if (row.getSnapshot() != null) return row.getSnapshot();
        if (!"indexed_document".equals(row.getType()) || row.getDocumentIdentifier() == null
                || row.getChunkId() == null || row.getDocumentVersion() == null) {
            return null;
        }
        try {
            var found = jdbc.query(
                    """
                    SELECT c.content FROM rag_document_chunks c
                    JOIN rag_documents d ON d.id = c.document_id
                    WHERE d.owner_id = ? AND d.document_id = ? AND d.document_version = ? AND c.chunk_id = ?
                    """,
                    (rs, i) -> rs.getString(1),
                    userId, row.getDocumentIdentifier(), row.getDocumentVersion(), row.getChunkId());
            if (found.isEmpty()) return null;
            String content = found.getFirst();
            return content.length() > 1400 ? content.substring(0, 1400) : content;
        } catch (org.springframework.dao.DataAccessException ignored) {
            return null;
        }
    }

    private static String text(JsonNode item, String field) {
        return item.has(field) ? item.path(field).asString() : null;
    }
}
