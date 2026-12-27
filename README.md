# Nevis Search API

Kotlin/Spring Boot API for searching clients and their documents using lexical, fuzzy, and semantic search.

## Prerequisites

- JDK 21
- Docker with Docker Compose

## Run locally

```bash
docker compose up -d db
./gradlew bootRun
```

Flyway creates the PostgreSQL schema automatically. The first startup downloads the DJL embedding model; subsequent startups reuse the local cache.

- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI: `http://localhost:8080/v3/api-docs`

## API

- `POST /clients` — create a client.
- `POST /clients/{id}/documents` — create and index a document.
- `GET /search?q=...&limit=20` — search clients and documents.

## Example searches

Responses below are illustrative; scores depend on the stored data and embedding model.

Find a client by part of an email:

```bash
curl 'http://localhost:8080/search?q=NevisWealth'
```

```json
[
  {
    "type": "client",
    "id": "11111111-1111-1111-1111-111111111111",
    "name": "John Doe",
    "email": "john.doe@neviswealth.com",
    "score": 0.01639,
    "matched_by": ["email_substring"]
  }
]
```

Find a document by related meaning:

```bash
curl 'http://localhost:8080/search?q=address%20proof'
```

```json
[
  {
    "type": "document",
    "id": "22222222-2222-2222-2222-222222222222",
    "client_id": "11111111-1111-1111-1111-111111111111",
    "title": "Utility bill",
    "snippet": "Electricity bill confirming the residential address",
    "score": 0.01311,
    "matched_by": ["semantic"]
  }
]
```

If semantic search is unavailable, lexical results are returned with `X-Search-Degraded: semantic_unavailable`.

## Tests

```bash
./gradlew test
```

Run the full build, including PostgreSQL and real-model tests:

```bash
RUN_DOCKER_TESTS=true RUN_MODEL_TESTS=true ./gradlew clean build
```

## More documentation

- [Deployment and API credentials](Deployment.md)
- [Architecture](Architecture.md)
- [Assumptions and search behavior](Assumptions.md)
