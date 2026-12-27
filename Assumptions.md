# Assumptions and search behavior

Only non-obvious decisions not specified in the PDF are listed here.

## Assumptions

- **English only.** Names, descriptions, document text, and queries are assumed to be English. PostgreSQL uses the `english` text-search configuration, and the embedding model is selected and tested for English. Other languages have no quality guarantees.
- **UUID identifiers.** The PDF defines IDs as strings; this implementation chooses UUID consistently for clients and documents.
- **Email is not unique.** The PDF does not define email as a business identifier, so multiple clients may share an address.
- **Synchronous indexing.** A document and a nonempty client description are embedded before creation. An embedding failure returns `503` instead of saving an entity that cannot participate in semantic search.
- **The embedding model is part of the data format.** Stored vectors are comparable only when produced by the same model version and vectorization logic. Any model upgrade or change in vectorization requires regenerating all client-description and document embeddings before semantic search can be used again; mixing old and new vectors makes similarity results invalid. A dimension change also requires a database migration.
- **One embedding per document.** A document is treated as one semantic object; long documents are not split into chunks.
- **Single shared data space.** Multi-tenancy and per-user data visibility are outside the assignment.

## Search

| Data | Search methods | Why |
|---|---|---|
| Client email, first name, last name, and full name | Case-insensitive exact, prefix, substring, and trigram fuzzy matching | These are short structured values. Substring matching handles queries such as `NevisWealth`; trigrams tolerate typos. Semantic embeddings are less useful for identifiers and short names. |
| Client description | Case-insensitive substring matching plus semantic cosine similarity | Substring matching preserves direct phrase lookup, while embeddings find related wording and concepts. |
| Client social links | Exact, prefix, substring, and trigram matching over normalized URLs | URLs need case-insensitive partial matching and typo tolerance. If the query host exists, fuzzy scoring compares paths within that host so a shared host such as `vk.com` does not make unrelated profiles equally relevant. Otherwise, the full normalized URL is used to support host typos. |
| Document title and content | English full-text search plus semantic cosine similarity over `title + content` | Full-text search handles direct terms and English stemming, with title weighted above content. Embeddings find related terms, such as `address proof` matching a document about a `utility bill`. |

Each client/document is returned once. Four ranked channels — client lexical, client-description semantic, document lexical, and document semantic — are combined using weighted RRF. It merges by rank instead of directly comparing incompatible trigram, full-text, and cosine scores. Lexical channels have weight `1.0`, semantic channels `0.8`; the final score is an ordering heuristic, not a probability.

Search returns a bounded top-N list without pagination. Candidate pools are also bounded, so broad queries can reduce recall when the number of matches exceeds the pool capacity.

If query embedding fails, lexical results are still returned with `X-Search-Degraded: semantic_unavailable`; the caller must treat that response as incomplete.
