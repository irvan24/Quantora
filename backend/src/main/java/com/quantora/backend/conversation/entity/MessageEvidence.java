package com.quantora.backend.conversation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

import java.time.LocalDate;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "conversation_message_evidence", uniqueConstraints = {
        @UniqueConstraint(name = "uk_conversation_message_evidence", columnNames = {"message_id", "ordinal"})
})
public class MessageEvidence {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Message message;

    @Column(nullable = false, updatable = false)
    private short ordinal;

    @Column(nullable = false, updatable = false, length = 12)
    private String role;

    @Column(name = "evidence_id", nullable = false, updatable = false, length = 96)
    private String evidenceId;

    @Column(name = "citation_number", updatable = false)
    private Short citationNumber;

    @Column(name = "source_id", nullable = false, updatable = false, length = 63)
    private String sourceId;

    @Column(name = "source_name", nullable = false, updatable = false, length = 384)
    private String sourceName;

    @Column(nullable = false, updatable = false, length = 64)
    private String provider;

    @Column(nullable = false, updatable = false, length = 32)
    private String type;

    @Column(nullable = false, updatable = false, length = 384)
    private String title;

    @Column(updatable = false, length = 384)
    private String url;

    @Column(updatable = false, length = 20)
    private String ticker;

    @Column(updatable = false, length = 200)
    private String company;

    @Column(updatable = false, length = 220)
    private String section;

    @Column(updatable = false)
    private Integer page;

    @Column(name = "publication_date", updatable = false)
    private LocalDate publicationDate;

    @Column(name = "fiscal_period", updatable = false, length = 32)
    private String fiscalPeriod;

    @Column(name = "document_identifier", updatable = false, length = 64)
    private String documentIdentifier;

    @Column(name = "chunk_id", updatable = false, length = 64)
    private String chunkId;

    @Column(name = "document_version", updatable = false, length = 64)
    private String documentVersion;

    @Column(updatable = false, columnDefinition = "text")
    private String snapshot;

    @Column(name = "snapshot_allowed", nullable = false, updatable = false)
    private boolean snapshotAllowed;

    @Column(updatable = false, length = 280)
    private String relevance;

    @Column(name = "retrieval_score", updatable = false)
    private Double retrievalScore;

    @Column(name = "rerank_score", updatable = false)
    private Double rerankScore;

    public MessageEvidence(Message message, short ordinal, String role, String evidenceId, Short citationNumber,
                           String sourceId, String sourceName, String provider, String type, String title, String url,
                           String ticker, String company, String section, Integer page, LocalDate publicationDate,
                           String fiscalPeriod, String documentIdentifier, String chunkId, String documentVersion,
                           String snapshot, boolean snapshotAllowed, String relevance, Double retrievalScore,
                           Double rerankScore) {
        this.message = message;
        this.ordinal = ordinal;
        this.role = role;
        this.evidenceId = evidenceId;
        this.citationNumber = citationNumber;
        this.sourceId = sourceId;
        this.sourceName = sourceName;
        this.provider = provider;
        this.type = type;
        this.title = title;
        this.url = url;
        this.ticker = ticker;
        this.company = company;
        this.section = section;
        this.page = page;
        this.publicationDate = publicationDate;
        this.fiscalPeriod = fiscalPeriod;
        this.documentIdentifier = documentIdentifier;
        this.chunkId = chunkId;
        this.documentVersion = documentVersion;
        this.snapshot = snapshot;
        this.snapshotAllowed = snapshotAllowed;
        this.relevance = relevance;
        this.retrievalScore = retrievalScore;
        this.rerankScore = rerankScore;
    }
}
