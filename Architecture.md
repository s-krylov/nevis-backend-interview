# Architecture

## Overview

Nevis Search API is a modular monolith built with Kotlin, Spring Boot Web MVC, Spring JDBC, and PostgreSQL. The synchronous stack matches the application's blocking database and inference calls; WebFlux would not provide a practical benefit here.

```text
HTTP client
     │
     ▼
Controllers → Services → Repositories
                    │
                    ▼
             EmbeddingProvider
                    │
                    ▼
       DJL / PyTorch inside the JVM

Repositories
     │
     ▼
PostgreSQL: clients, social links, documents, and embeddings
```

## Components

- **Controllers** expose the REST API, validate requests, and use DTOs generated from `src/main/resources/openapi/search-api.yaml`.
- **Services** implement client creation, document creation, and search use cases.
- **Repositories** contain PostgreSQL-specific SQL and map results through `JdbcTemplate`.
- **EmbeddingProvider** abstracts vector generation. The production implementation uses DJL, PyTorch, and `all-MiniLM-L6-v2` inside the JVM; tests can substitute a fake provider.
- **ClientRanker** orders client candidates using field-level match scores.
- **WeightedRrf** merges client and document channels, removes duplicates, and produces a deterministic top-N list.
- **SnippetGenerator** creates document snippets for search results.

## Data and indexing

Flyway manages the schema. PostgreSQL stores clients, normalized social links in `client_social_links`, and documents with their embeddings.

- `pg_trgm` and GIN indexes support partial and fuzzy client search.
- A generated `tsvector` and GIN index support English document full-text search, with title weighted above content.
- `pgvector` stores client-description and document embeddings; HNSW indexes support cosine nearest-neighbor search.

The embedding model is loaded once at startup. Inference is serialized by a fair lock to limit CPU and native-memory usage, and a bounded Caffeine cache stores repeated embedding results.

## Request flows

**Creation.** Client descriptions and documents are embedded synchronously before persistence. A client and its social links are written in one transaction; a document and its embedding are written by one insert. An embedding failure returns `503` without saving the entity.

**Search.** The service runs client lexical and document lexical channels, calculates one query embedding, and reuses it for client-description and document semantic channels. Weighted RRF combines the four ranked lists before applying the response limit. If query embedding fails, lexical results are returned with `X-Search-Degraded: semantic_unavailable`.

Field-specific search behavior, model-change requirements, and business assumptions are documented in `Assumptions.md`.

## Deployment

Jib builds an OCI image in `exploded` mode with separate dependency, resource, and application-class layers. The deployment Compose stack contains nginx, Authelia, the API, and PostgreSQL. Only nginx is published; Authelia verifies Basic credentials and group membership before nginx proxies requests to the API.

The DJL model cache and PostgreSQL data are stored in named volumes. Startup and credentials are documented in `Deployment.md`.

## Testing

- Unit tests cover services, repositories, ranking, RRF, snippets, caching, and embedding-output validation.
- MockMvc tests cover HTTP mappings, validation, and error responses.
- Testcontainers tests run PostgreSQL-specific integration and end-to-end flows.
- A separately enabled smoke test verifies the real embedding model.

Docker and real-model tests are skipped by default; their commands are documented in `README.md`.
