# EduPulse AI RAG platform: Epic 1, Story 1: Static PDF ingestion, updates and deletes

Maven multi-module project: Spring Boot 4.0.7, Spring Cloud 2025.1.2, Spring AI 2.0.0, Java 21, PostgreSQL + pgvector, Ollama (embeddings).
Modules: `eureka-server`, `api-gateway`, `ingest-static` (this task), and placeholders `ingest-dynamic`, `retrieval-pre`, `retrieval-post` for the next stories.

## What Task 1 does

```
PDF in ./resources  ->  page text (PDFBox)  ->  cleaning  ->  structure-aware chunks (with overlap)
                    ->  embedding (Ollama nomic-embed-text, 768 dims)  ->  pgvector table `vector_store`
```

* **doc_id**: `doc-` + first 16 hex chars of SHA-256 of the lower-cased file path inside `resources/`. Stays the same when the content changes (needed for Task 2).
* **checksum**: SHA-256 of the file bytes.
* **Metadata on every chunk**: `doc_id`, `version` (starts at 1 and increments on updates), `source`, `page`, `chunk_index`, `checksum`, plus `embedding_model` and `section`.
* **Chunk id**: deterministic UUID from `doc_id + checksum + chunk_index`; storing a chunk twice overwrites it.
* **Re-run of the same file**: skipped (`SKIPPED_UNCHANGED`), no duplicates.
* **Same path, different content**: detected by SHA-256 checksum, then ingested as the next document version. New chunks and removal of old chunks run in one PostgreSQL transaction.
* **Failed update**: the transaction rolls back, leaving the previous version intact; queries see the old or new version, never a partial mixture or empty replacement.
* **Failure while storing a new document**: the same transaction rolls back, so nothing is stored and a half-stored document can never be mistaken for a complete one (not even after a crash).
* **Two writers of the same document** (startup scan and a REST call, or two instances): a PostgreSQL advisory lock per `doc_id` makes them run one after the other.
* **A bad file never stops a scan**: logged and reported as `FAILED`.
* **Path safety**: only PDFs inside the resources folder are accepted.

### Chunking rules
* Size and overlap are approximate tokens (1 token ~ 4 characters). `size >= 100`, `0 <= overlap <= size/2`; invalid values stop the service at startup.
* Headings (`1.2 Scope`, `Article 5. Penalties`, ALL CAPS lines) start a new chunk, without overlap across headings.
* Tables stay in one chunk and are split only between rows; rows are stored as `a | b | c`. Cells are found from the gaps between words in the PDF (a gap wider than one font size starts a new cell).
* Multi-column pages are read column by column (content-stream order), so lines of neighbouring columns are never interleaved.
* Paragraphs are split on sentence boundaries, and the overlap starts on a sentence when possible. Chunks never cross a page, so `page` is exact; the one exception is a sentence that runs over a page break, which is completed on the page where it starts. A heading at the bottom of a page stays with its text on the next page.
* Garbled pages (over 30% unreadable characters) are skipped and logged. Ligatures, soft hyphens, control characters, private-use glyphs and line-end hyphenation are cleaned.

## Configuration

| Property | Env var (`.env`) | Default | Meaning |
|---|---|---|---|
| `app.chunk.size` | `CHUNK_SIZE` | 800 | max chunk size, approx. tokens |
| `app.chunk.overlap` | `CHUNK_OVERLAP` | 100 | overlap between consecutive chunks |
| `spring.ai.ollama.embedding.options.model` | `EMBEDDING_MODEL` | nomic-embed-text | embedding model, stored in metadata |
| `spring.ai.vectorstore.pgvector.dimensions` | `EMBEDDING_DIMENSIONS` | 768 | must match the model; changing the model means re-indexing |
| `spring.ai.ollama.base-url` | `OLLAMA_BASE_URL` | `http://host.docker.internal:11434` (Compose) / `http://localhost:11434` (IntelliJ) | where Ollama runs |
| `app.resources.path` | `APP_RESOURCES_PATH` | `/data/resources` (Compose) / `./resources` | folder with PDFs (mounted read-only) |
| `app.ingest.on-startup` | `APP_INGEST_ON_STARTUP` | true | scan the folder when the service is ready |

No real secrets are committed. `.env.example` contains local-only placeholders for Compose's required variables; change them for non-local deployments. Keep `.env` local (it is git-ignored). Ollama runs on the host and needs no API key.

## Run

In PowerShell, from the repository root:

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
ollama pull nomic-embed-text
docker compose up --build -d
docker compose ps
```
The `if` guard keeps an existing `.env` from being overwritten. Ollama must be running on the host before startup ingestion begins. Only the gateway (8080) is public; Eureka (8761) and Postgres (5432) listen on localhost only.

## REST API (through the gateway, port 8080)

| Method and path | Purpose |
|---|---|
| `POST /ingest-static/ingest/scan` | ingest every PDF in the resources folder |
| `POST /ingest-static/ingest/file?name=<file.pdf>` | ingest one PDF |
| `GET  /ingest-static/ingest/sample?count=20` | random stored chunks for the manual quality check (max 100) |
| `GET  /ingest-static/ingest/documents` | stored documents: `docId`, source, version, checksum, chunk count |
| `DELETE /ingest-static/ingest/documents/{docId}` | delete all chunks of a document (Task 3) |
| `DELETE /ingest-static/ingest/documents?name=<file.pdf>` | same, by file name |
| `GET  /ingest-static/ingest/orphans` | orphan check over the whole table |
| `GET  /ingest-static/ingest/search?q=<text>&k=5` | similarity search, to confirm deleted content is no longer returned |

Status values: `INGESTED`, `SKIPPED_UNCHANGED`, `UPDATED`, `FAILED`. An unchanged checksum skips extraction and storage; an update increments the stored document version. Errors for a single file return HTTP 400 with `{"error": "..."}`. A batch scan logs and reports a failed file while continuing with the remaining PDFs.

## Task 2: Update process

1. `doc_id` is stable for the path while SHA-256 `checksum` identifies the bytes, so each scan can distinguish unchanged and changed PDFs. An unchanged file is skipped before it is even parsed.
2. The update extracts and chunks the changed PDF using `max(stored version) + 1`; the prior chunks remain in place while the replacement chunks are prepared.
3. `PgVectorChunkRepository.replaceDocument` takes a per-document advisory lock, adds the replacement chunks (embedding included) and deletes chunks with any other checksum, all inside one Spring-managed PostgreSQL transaction. Other connections keep seeing the old version until the commit, then only the new one. If embedding, insertion, or deletion fails, PostgreSQL rolls back both operations.
4. After a successful commit, the result reports `UPDATED` and the replacement chunk count. A subsequent scan with the same bytes reports `SKIPPED_UNCHANGED`.

Demo: `docs/task2-demo/sample-tables-v2.pdf` is a changed version of `resources/sample-tables.pdf` (higher fees, two more categories, one more region, a new section). Copy it over `resources/sample-tables.pdf` and call `POST /ingest-static/ingest/file?name=sample-tables.pdf`: the result is `UPDATED`, version 2, 5 chunks (was 4). It is kept outside `resources/` on purpose: a copy inside would be ingested as a second document.

## Task 3: Delete process

1. `DELETE /ingest/documents/{docId}` (or `?name=file.pdf`, which computes the same `doc_id`) looks the document up. If no chunk has that `doc_id`, nothing changes and the answer is HTTP 404 with `"status": "NOT_FOUND"` and `"message": "No document with doc_id ... exists; nothing was deleted"`. Deleting twice is therefore safe.
2. `PgVectorChunkRepository.deleteDocument` removes every chunk with that `doc_id` (all versions) in one transaction, under the same per-document advisory lock as ingestion, so a delete never interleaves with an update of the same document.
3. Afterwards the service counts the rows still carrying the `doc_id` (must be 0) and runs the **orphan check** over the whole table. An orphaned vector is a row no document owns any more: a row missing one of the six metadata keys, a row without an embedding, or a row of an older version of a document that has a newer one (left by an interrupted, non-atomic update; the old code could leave these). The result reports each count and `orphanVectors`; the same check is available at `GET /ingest/orphans`.
4. The answer is HTTP 200 with `"status": "DELETED"`, `deletedChunks`, `remainingChunks: 0` and the orphan report. If the PDF is still in the resources folder, the message says so: the next scan would ingest it again, so remove the file to delete the document for good. The delete never touches the file itself (the folder is mounted read-only).

Example (PowerShell):

```powershell
Invoke-RestMethod http://localhost:8080/ingest-static/ingest/documents
Invoke-RestMethod -Method Delete http://localhost:8080/ingest-static/ingest/documents/doc-dc2087d85183ba30
Invoke-RestMethod http://localhost:8080/ingest-static/ingest/orphans
Invoke-RestMethod "http://localhost:8080/ingest-static/ingest/search?q=Category 1 Team A cost per GB&k=5"
```

## Tests

```powershell
mvn -pl ingest-static -am test
```

* **Unit tests** (49): chunking, cleaning, PDF extraction, the ingestion service with an in-memory store.
* **Integration tests** (11, `PgVectorIngestionIntegrationTest`): the real Spring context, `PgVectorStore` and transactions on a real PostgreSQL + pgvector database; only the embedding model is replaced by a deterministic fake, so Ollama is not needed. They start a `pgvector/pgvector:pg16` container when Docker is running, or use an existing database when `IT_DB_URL`, `IT_DB_USER` and `IT_DB_PASSWORD` are set (it needs the `vector`, `hstore` and `uuid-ossp` extensions, as in `init-db/`). Without either they are reported as skipped.

| Integration test | Proves |
|---|---|
| `sampleSetIsIngestedEndToEndWithFullMetadataOnEveryChunk` | the three sample PDFs end to end; every row has all six metadata keys and an embedding; table rows keep their columns |
| `reRunningTheSameFilesCreatesNoDuplicates` | second scan is `SKIPPED_UNCHANGED`, row count unchanged, no duplicate `(doc_id, chunk_index)` |
| `changedFileIsDetectedAndChunkCountAfterUpdateMatchesExpected` | changed checksum is detected; **after the update the stored chunk count equals the expected count**; only the new checksum and version 2 remain |
| `readersNeverSeeAMixOrAnEmptyResultDuringAnUpdate` | while the update has already inserted new rows, another connection still sees exactly the old version (never a mix, never empty) |
| `failureMidUpdateLeavesThePreviousVersionIntact` | embedding fails after part of the new version was inserted: the table is byte-for-byte the same as before; a retry then succeeds |
| `failureDuringFirstIngestStoresNothingAndCanBeRetried` | a failed first ingest leaves no partial document |
| `deletingByDocIdRemovesAllItsChunksAndTheOrphanCheckReportsZero` | delete removes every chunk of the document and nothing else; orphan check reports 0 |
| `aQueryAboutDeletedContentNoLongerReturnsIt` | a similarity search that returned the chunk as top hit no longer returns anything from the deleted document |
| `deletingANonExistentDocumentIsSafeAndReturnsAClearMessage` | unknown `doc_id`: `NOT_FOUND`, clear message, table unchanged row for row |
| `deletingAnUpdatedDocumentRemovesEveryVersion` | delete by file name after an update leaves 0 rows |
| `orphanCheckFindsLeftoverVectors` | the check is not trivially zero: it finds a stale-version row and a row without `doc_id` |

## Test results

Environment: Linux, Java 21, Maven 3.9, PostgreSQL 16 + pgvector 0.6, 2026-12-06.

| Check | Result |
|---|---|
| `mvn -pl ingest-static -am test`: 60 tests (49 unit + 11 integration on real pgvector) | OK, 0 failures |
| Integration tests fail when `@Transactional` is removed from `replaceDocument` (3 of 6 fail), so they really test atomicity | OK |
| Service jar started against PostgreSQL: startup scan ingests 3 PDFs (8 / 4 / 8 chunks) | OK |
| Every stored row has `doc_id`, `version`, `source`, `page`, `chunk_index`, `checksum` (SQL check: 0 rows missing a key) | OK |
| Re-run: all `SKIPPED_UNCHANGED`, count stays 20 | OK |
| Update `sample-tables.pdf` to v2: `UPDATED`, version 2, 5 chunks; re-run skips it | OK |
| Update while the embedding service is down: HTTP 400 "previous chunks were retained", old 4 chunks still there; retry succeeds | OK |
| Broken file in the folder: reported `FAILED`, the other files continue | OK |
| Missing file: HTTP 400 `{"error":"File not found: nope.pdf"}` | OK |
| Task 3 via REST: `DELETE /ingest/documents/{docId}` removes 4 of 4 chunks, `remainingChunks` 0, orphan check 0; the search that returned the deleted chunk (score 1.0) no longer returns it; deleting again gives HTTP 404 `NOT_FOUND` "nothing was deleted"; delete by name works | OK |
| Manual check of 20 random chunks (`GET /ingest/sample?count=20`): no broken or garbled text, tables keep columns, columns not interleaved | OK, see [docs/manual-check-20-chunks.md](docs/manual-check-20-chunks.md) |

Embeddings in this run came from a local stand-in for Ollama, because Ollama could not be installed in the test environment. The stored text does not depend on the embedding model, but run the stack once with real Ollama (`docker compose up`) before the demo.

## Acceptance criteria

| Criterion | Where |
|---|---|
| **Task 1** | |
| Sample PDFs incl. tables and multiple columns ingested end to end | `resources/` (`sample-tables.pdf`, `sample-two-columns.pdf`, `sample-policy.pdf`), startup scan; `sampleSetIsIngestedEndToEndWithFullMetadataOnEveryChunk` |
| Full metadata schema on every chunk | `Chunk.metadata()`; `ingestsAPdfWithFullMetadataOnEveryChunk`, `sampleSetIsIngestedEndToEndWithFullMetadataOnEveryChunk` |
| Chunk size, overlap, embedding model configurable and documented | Configuration table above |
| Re-running the same file creates no duplicates | `reRunningTheSameFileCreatesNoDuplicates`, `reRunningTheSameFilesCreatesNoDuplicates` (real DB) |
| Task 3 via REST: `DELETE /ingest/documents/{docId}` removes 4 of 4 chunks, `remainingChunks` 0, orphan check 0; the search that returned the deleted chunk (score 1.0) no longer returns it; deleting again gives HTTP 404 `NOT_FOUND` "nothing was deleted"; delete by name works | OK |
| Manual check of 20 random chunks shows no broken or garbled text | `GET /ingest/sample?count=20`; result in `docs/manual-check-20-chunks.md` |
| **Task 2** | |
| Changed file detected by checksum, unchanged file skipped | `changedFileIsDetectedAndChunkCountAfterUpdateMatchesExpected`, `reRunningTheSameFilesCreatesNoDuplicates` |
| Old chunks replaced atomically: never a mix, never empty | `replaceDocument` (one transaction + advisory lock); `readersNeverSeeAMixOrAnEmptyResultDuringAnUpdate` |
| Failure mid-update leaves the previous version intact | `failureMidUpdateLeavesThePreviousVersionIntact`, `failedUpdateRetainsPreviousChunksAndCanBeRetried` |
| Test confirms chunk count after the update matches the expected count | `changedFileIsDetectedAndChunkCountAfterUpdateMatchesExpected` (expected count computed independently from the new file) |
| **Task 3** | |
| Deleting by doc_id removes all of its chunks | `DeletionService`, `deleteDocument`; `deletingByDocIdRemovesAllItsChunksAndTheOrphanCheckReportsZero`, `deletingAnUpdatedDocumentRemovesEveryVersion` |
| A query about the deleted content no longer returns it | `aQueryAboutDeletedContentNoLongerReturnsIt`; `GET /ingest/search` |
| An orphan check reports zero leftover vectors | `orphanCheck` (in every delete result and `GET /ingest/orphans`); `orphanCheckFindsLeftoverVectors` proves it detects leftovers |
| Deleting a non-existent document is safe and returns a clear message | `deletingANonExistentDocumentIsSafeAndReturnsAClearMessage`, `deletingANonExistentDocumentIsSafeAndSaysSo`, `deletingTwiceIsSafe` |

## Known limits

* Table and column detection are heuristics. Tables whose cells PDFBox returns on separate lines, or whose columns are closer than one font size, are stored as running text (no data lost).
* Scanned PDFs (images only) are rejected with a clear message; there is no OCR.
* The PDFBox warning `Using fallback font LiberationSans` is harmless: the container lacks the PDF's standard font and uses a substitute; text extraction is not affected.
* The manifest is Story 1 Task 4.

## Definition of done (baseline), for the team
- [ ] Code reviewed and merged to main
- [x] Tests pass (60/60, see Test results)
- [x] No secrets in the repository (only local placeholders in `.env.example`)
- [x] README updated
- [ ] Demo to the product owner
