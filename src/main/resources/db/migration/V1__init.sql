CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE clients (
    id                    UUID PRIMARY KEY,
    first_name            TEXT NOT NULL,
    last_name             TEXT NOT NULL,
    email                 TEXT NOT NULL,
    description           TEXT NULL,
    description_embedding VECTOR(384) NULL,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE client_social_links (
    client_id   UUID NOT NULL REFERENCES clients(id) ON DELETE CASCADE,
    link_order  INTEGER NOT NULL,
    url         TEXT NOT NULL,
    search_text TEXT NOT NULL,
    host      TEXT NULL,
    path        TEXT NULL,
    PRIMARY KEY (client_id, link_order),
    UNIQUE (client_id, url)
);

CREATE TABLE documents (
    id            UUID PRIMARY KEY,
    client_id     UUID NOT NULL REFERENCES clients(id) ON DELETE CASCADE,
    title         TEXT NOT NULL,
    content       TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    embedding     VECTOR(384) NOT NULL,
    search_vector TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('english', coalesce(title, '')), 'A')
        ||
        setweight(to_tsvector('english', coalesce(content, '')), 'B')
    ) STORED
);

CREATE INDEX clients_email_trgm_idx
    ON clients USING gin (email gin_trgm_ops);

CREATE INDEX clients_first_name_trgm_idx
    ON clients USING gin (first_name gin_trgm_ops);

CREATE INDEX clients_last_name_trgm_idx
    ON clients USING gin (last_name gin_trgm_ops);

CREATE INDEX clients_full_name_trgm_idx
    ON clients USING gin ((first_name || ' ' || last_name) gin_trgm_ops);

CREATE INDEX clients_description_trgm_idx
    ON clients USING gin (description gin_trgm_ops);

CREATE INDEX client_social_links_search_text_trgm_idx
    ON client_social_links USING gin (search_text gin_trgm_ops);

CREATE INDEX client_social_links_host_idx
    ON client_social_links (host);

CREATE INDEX client_social_links_path_trgm_idx
    ON client_social_links USING gin (path gin_trgm_ops);

CREATE INDEX documents_search_vector_gin_idx
    ON documents USING gin (search_vector);

CREATE INDEX clients_description_embedding_hnsw_idx
    ON clients USING hnsw (description_embedding vector_cosine_ops)
    WHERE description_embedding IS NOT NULL;

CREATE INDEX documents_embedding_hnsw_idx
    ON documents USING hnsw (embedding vector_cosine_ops);
