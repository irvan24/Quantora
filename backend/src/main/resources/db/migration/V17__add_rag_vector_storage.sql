CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE rag_documents (
    id UUID PRIMARY KEY,
    document_id VARCHAR(64) NOT NULL,
    document_version VARCHAR(64) NOT NULL,
    owner_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
    content_hash VARCHAR(64) NOT NULL,
    source_id VARCHAR(63) NOT NULL,
    metadata JSONB NOT NULL CHECK (jsonb_typeof(metadata) = 'object'),
    UNIQUE NULLS NOT DISTINCT (owner_id, document_id, document_version)
);

CREATE TABLE rag_document_chunks (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES rag_documents(id) ON DELETE CASCADE,
    chunk_id VARCHAR(64) NOT NULL,
    chunk_index INTEGER NOT NULL CHECK (chunk_index >= 0),
    content_hash VARCHAR(64) NOT NULL,
    content TEXT NOT NULL CHECK (length(content) > 0),
    metadata JSONB NOT NULL CHECK (jsonb_typeof(metadata) = 'object'),
    UNIQUE (document_id, chunk_id),
    UNIQUE (document_id, chunk_index)
);

CREATE TABLE rag_chunk_embeddings (
    chunk_id UUID NOT NULL REFERENCES rag_document_chunks(id) ON DELETE CASCADE,
    provider VARCHAR(64) NOT NULL,
    model VARCHAR(160) NOT NULL,
    model_revision VARCHAR(160) NOT NULL,
    preprocessing_version VARCHAR(160) NOT NULL,
    embedding VECTOR(1024) NOT NULL,
    PRIMARY KEY (chunk_id, provider, model, model_revision, preprocessing_version)
);

-- Accounts are also soft-deleted. Remove their private corpus in the same transaction.
CREATE FUNCTION rag_purge_deleted_owner() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM rag_documents WHERE owner_id = NEW.id;
    RETURN NEW;
END;
$$;

CREATE TRIGGER rag_cleanup_on_account_deletion
    AFTER UPDATE OF deleted_at ON users
    FOR EACH ROW WHEN (OLD.deleted_at IS NULL AND NEW.deleted_at IS NOT NULL)
    EXECUTE FUNCTION rag_purge_deleted_owner();
