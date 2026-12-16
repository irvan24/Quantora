ALTER TABLE rag_documents
    ADD COLUMN expected_chunk_count INTEGER CHECK (expected_chunk_count > 0),
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CHECK (NOT active OR expected_chunk_count IS NOT NULL);

CREATE UNIQUE INDEX rag_one_active_version
    ON rag_documents (owner_id, document_id) NULLS NOT DISTINCT WHERE active;
