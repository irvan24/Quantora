package com.quantora.backend.conversation.repository;

import com.quantora.backend.conversation.entity.ConversationSubmission;
import com.quantora.backend.conversation.entity.SubmissionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository extends JpaRepository<ConversationSubmission, UUID> {

    @Query("""
            select submission.conversation.id from ConversationSubmission submission
            where submission.userId = :userId and submission.clientMessageId = :clientMessageId
            """)
    Optional<UUID> findConversationId(Long userId, UUID clientMessageId);

    Optional<ConversationSubmission> findByUserIdAndClientMessageId(Long userId, UUID clientMessageId);

    Optional<ConversationSubmission> findByConversationIdAndStatus(UUID conversationId, SubmissionStatus status);

    @Modifying
    @Query("""
            update ConversationSubmission submission
            set submission.status = com.quantora.backend.conversation.entity.SubmissionStatus.FAILED,
                submission.attemptId = null, submission.leaseUntil = null
            where submission.id = :id and submission.attemptId = :attemptId
            """)
    void failAttempt(UUID id, UUID attemptId);
}
