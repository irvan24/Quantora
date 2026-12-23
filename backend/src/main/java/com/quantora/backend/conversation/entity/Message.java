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
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "conversation_messages", uniqueConstraints = {
        @UniqueConstraint(name = "uk_conversation_messages_sequence", columnNames = {"conversation_id", "sequence_number"}),
        @UniqueConstraint(name = "uk_conversation_messages_client_id", columnNames = {"conversation_id", "client_message_id"})
})
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Conversation conversation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 9)
    private MessageRole role;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sequence_number", nullable = false, updatable = false)
    private long sequenceNumber;

    @Column(name = "client_message_id", updatable = false)
    private UUID clientMessageId;

    @Column(name = "platform_resources", updatable = false, length = 320)
    private String platformResources;

    @Column(name = "citation_metadata", updatable = false, columnDefinition = "text")
    private String citationMetadata;

    @Column(name = "activity_stages", updatable = false, length = 128)
    private String activityStages;

    @Column(name = "tool_events", updatable = false, length = 1024)
    private String toolEvents;

    public Message(Conversation conversation, MessageRole role, String content, long sequenceNumber, UUID clientMessageId, String platformResources, String citationMetadata, String activityStages) {
        this(conversation, role, content, sequenceNumber, clientMessageId, platformResources, citationMetadata, activityStages, null);
    }

    public Message(Conversation conversation, MessageRole role, String content, long sequenceNumber, UUID clientMessageId, String platformResources, String citationMetadata, String activityStages, String toolEvents) {
        this.toolEvents = toolEvents;
        this.activityStages = activityStages;
        this.citationMetadata = citationMetadata;
        this.platformResources = platformResources;
        this.conversation = conversation;
        this.role = role;
        this.content = content;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.sequenceNumber = sequenceNumber;
        this.clientMessageId = clientMessageId;
    }
}
