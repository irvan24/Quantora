package com.quantora.backend.conversation.repository;

import com.quantora.backend.conversation.entity.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    Page<Message> findAllByConversationIdAndConversationUserId(UUID conversationId, Long userId, Pageable pageable);

    List<Message> findByConversationIdAndConversationUserIdAndSequenceNumberLessThanEqualOrderBySequenceNumberDesc(
            UUID conversationId, Long userId, long sequenceNumber, Pageable pageable);

    Optional<Message> findByIdAndConversationIdAndConversationUserId(UUID id, UUID conversationId, Long userId);

    Optional<Message> findByConversationIdAndClientMessageId(UUID conversationId, UUID clientMessageId);

    @Query("select coalesce(max(message.sequenceNumber), 0) from Message message where message.conversation.id = :conversationId")
    long lastSequenceNumber(UUID conversationId);
}
