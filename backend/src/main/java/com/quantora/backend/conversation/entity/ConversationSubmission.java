package com.quantora.backend.conversation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "conversation_submissions", uniqueConstraints = @UniqueConstraint(
        name = "uk_conversation_submissions_client", columnNames = {"user_id", "client_message_id"}))
public class ConversationSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Conversation conversation;

    @Column(name = "client_message_id", nullable = false, updatable = false)
    private UUID clientMessageId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_message_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Message userMessage;

    @Column(name = "assistant_message_id")
    private UUID assistantMessageId;

    @Column(name = "started_conversation", nullable = false, updatable = false)
    private boolean startedConversation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 9)
    private SubmissionStatus status;

    @Column(name = "attempt_id")
    private UUID attemptId;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "platform_context_fingerprint", updatable = false, length = 64)
    private String platformContextFingerprint;

    public ConversationSubmission(Long userId, Conversation conversation, UUID clientMessageId, Message userMessage,
                                  boolean startedConversation, String platformContextFingerprint) {
        this.platformContextFingerprint = platformContextFingerprint;
        this.userId = userId;
        this.conversation = conversation;
        this.clientMessageId = clientMessageId;
        this.userMessage = userMessage;
        this.startedConversation = startedConversation;
    }

    public void start(Instant leaseUntil) {
        status = SubmissionStatus.RUNNING;
        attemptId = UUID.randomUUID();
        this.leaseUntil = leaseUntil;
    }

    public void fail() {
        status = SubmissionStatus.FAILED;
        attemptId = null;
        leaseUntil = null;
    }

    public void complete(UUID assistantId) {
        status = SubmissionStatus.COMPLETED;
        assistantMessageId = assistantId;
        attemptId = null;
        leaseUntil = null;
    }
}
