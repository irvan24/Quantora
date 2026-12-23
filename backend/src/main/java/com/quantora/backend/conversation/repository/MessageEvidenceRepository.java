package com.quantora.backend.conversation.repository;

import com.quantora.backend.conversation.entity.MessageEvidence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface MessageEvidenceRepository extends JpaRepository<MessageEvidence, UUID> {

    List<MessageEvidence> findByMessage_IdAndMessage_Conversation_IdAndMessage_Conversation_UserIdOrderByOrdinal(
            UUID messageId, UUID conversationId, Long userId);

    List<MessageEvidence> findByMessage_IdAndMessage_Conversation_UserIdOrderByOrdinal(UUID messageId, Long userId);

    @Query("""
            select e.message.id, count(e), count(distinct coalesce(e.documentIdentifier, e.evidenceId))
            from MessageEvidence e
            where e.message.id in :ids
            group by e.message.id
            """)
    List<Object[]> countsByMessageIds(Collection<UUID> ids);
}
