package com.quantora.backend.conversation.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.quantora.backend.conversation.entity.MessageEvidence;

import java.time.LocalDate;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EvidenceResponse(
        UUID id,
        short ordinal,
        String role,
        String evidenceId,
        Short citationNumber,
        String sourceId,
        String sourceName,
        String provider,
        String type,
        String title,
        String url,
        String ticker,
        String company,
        String section,
        Integer page,
        LocalDate publicationDate,
        String fiscalPeriod,
        String documentIdentifier,
        String chunkId,
        String documentVersion,
        String snapshot,
        boolean snapshotAllowed,
        String relevance
) {
    public static EvidenceResponse from(MessageEvidence row, String snapshot) {
        return new EvidenceResponse(row.getId(), row.getOrdinal(), row.getRole(), row.getEvidenceId(),
                row.getCitationNumber(), row.getSourceId(), row.getSourceName(), row.getProvider(), row.getType(),
                row.getTitle(), row.getUrl(), row.getTicker(), row.getCompany(), row.getSection(), row.getPage(),
                row.getPublicationDate(), row.getFiscalPeriod(), row.getDocumentIdentifier(), row.getChunkId(),
                row.getDocumentVersion(), snapshot, row.isSnapshotAllowed(), row.getRelevance());
    }
}
