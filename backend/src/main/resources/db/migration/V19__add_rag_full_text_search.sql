ALTER TABLE rag_document_chunks
    ADD COLUMN search_vector tsvector
    GENERATED ALWAYS AS (to_tsvector('english'::regconfig, content)) STORED;

CREATE INDEX rag_chunk_search_vector_gin ON rag_document_chunks USING GIN (search_vector);
