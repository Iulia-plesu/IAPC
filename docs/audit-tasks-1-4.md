# Audit: Epic 1, Story 1, Tasks 1 to 4

Audit date: 2026-12-06. Baseline: `main` at `1923921` (merge of PR #2).

## Verdict on the original code

| Criterion | Before | Problem found | Now |
|---|---|---|---|
| **T1** Sample PDFs (tables, multi-column) ingested end to end | Partial | Table cells lost their columns (`Category 1 3 Team A $1.50`: is it "Category 1, 3" or "Category 13"?). In the two-column PDF, prose lines with a number ("...at least 3") were taken for table rows, so sentences were cut by line breaks. `task2-demo.pdf` was a byte-for-byte copy of `sample-tables.pdf`, so every scan stored the same document twice. | Fixed |
| **T1** Full metadata on every chunk | Met | None | Met, now also checked on a real database |
| **T1** Chunk size, overlap, embedding model configurable and documented | Met | None | Met |
| **T1** Re-running the same file creates no duplicates | Partial | Same file: OK. But a first ingest was not transactional: a crash halfway left a partial document that later runs skipped as "unchanged" forever. | Fixed |
| **T1** Manual check of 20 random chunks: no broken or garbled text | Not done | Never run (README checkbox open). Two tests for garbled text failed (`garbledPageIsSkippedAndOthersAreKept`, `textFullOfReplacementCharactersIsGarbled`): pages under 20 characters were never judged. Chunks also started mid-sentence at page breaks, and a heading at the bottom of a page was lost. | Done, 20 of 20 OK (`docs/manual-check-20-chunks.md`) |
| **T2** Changed file detected by checksum, unchanged skipped | Met | None | Met |
| **T2** Atomic replace: never a mix or an empty result | Mostly met | Single update: atomic (one transaction). But two writers of the same document at once (startup scan + REST call) could both commit and leave old and new chunks side by side. No test on a real database: the in-memory fake was atomic by construction, so the tests could not catch a real transaction problem. | Fixed: advisory lock + real-database test that watches from a second connection |
| **T2** Failure mid-update leaves previous version intact | Met in code, not proven | Only the in-memory fake was tested. | Proven on real PostgreSQL + pgvector |
| **T2** Test confirms chunk count after update matches expected | Weak | The test compared against a hard-coded `6` on the in-memory fake. | Real-database test compares with a count computed independently from the new file |
| Tests pass | No | 2 of 35 failed | 48 of 48 pass |

## Changes

* `PdfPageExtractor`: marks wide gaps between words on a line as cell boundaries, so table rows become `a | b | c`.
* `StructureAwareChunker`: a line counts as a numeric table row only when at least a third of its words are numbers; completes a sentence that runs over a page break on its first page; keeps a heading at the bottom of a page with its text; starts the overlap on a sentence when possible.
* `TextCleaner`: judges any text with at least 10 visible characters (was 20 characters in total); removes private-use glyphs.
* `PgVectorChunkRepository` / `IngestionService`: new and changed documents both go through one transactional write (insert new, delete other checksums) under a per-document PostgreSQL advisory lock.
* New `PgVectorIngestionIntegrationTest` (6 tests, real pgvector, Testcontainers or `IT_DB_URL`) and 7 new unit tests.
* `resources/task2-demo.pdf` removed (duplicate); real changed version in `docs/task2-demo/sample-tables-v2.pdf`.
* README: Task 2 steps, tests, test results, acceptance criteria for both tasks.
* `.ollamassist/` (IDE chat history) removed from the repository and git-ignored.

## Still to do by the team

* Run once with real Ollama (`docker compose up --build -d`) and repeat the 20-chunk check; the run here used a local stand-in for the embedding model.
* Review, merge, and demo (Definition of done).

## Task 3: Delete process (added 2026-12-06)

| Criterion | Status | Proof |
|---|---|---|
| Deleting by doc_id removes all of its chunks | Met | `deletingByDocIdRemovesAllItsChunksAndTheOrphanCheckReportsZero`, `deletingAnUpdatedDocumentRemovesEveryVersion` (real pgvector) |
| A query about the deleted content no longer returns it | Met | `aQueryAboutDeletedContentNoLongerReturnsIt` (similarity search before and after) |
| An orphan check reports zero leftover vectors | Met | orphan report in every delete result and at `GET /ingest/orphans`; `orphanCheckFindsLeftoverVectors` proves it finds real leftovers |
| Deleting a non-existent document is safe and returns a clear message | Met | HTTP 404, `NOT_FOUND`, "No document with doc_id ... exists; nothing was deleted"; table unchanged |

Added: `DeletionService`, `DeleteResult`, `OrphanReport`, `DocumentSummary`, `DocumentController` (`/ingest/documents`, `/ingest/orphans`, `/ingest/search`), `ChunkRepository.deleteDocument/sourceOf/documents/orphanCheck`, 7 unit tests and 5 integration tests. 60 of 60 tests pass.

## Task 4: Manifest and re-index (added 2026-12-06)

| Criterion | Status | Proof |
|---|---|---|
| The manifest records doc_id, checksum, version, timestamp, embedding model and chunk count | Met | table `ingest_manifest` (plus source, dimensions, `ingested_at`, `indexed_at`), written in the same transaction as the chunks; `manifestRecordsEveryFieldForEachDocument`, `manifestFollowsUpdatesFailuresAndDeletes` |
| A reconciliation script shows zero drift between manifest and vector database | Met | `scripts/reconcile.ps1`, `scripts/reconcile.sql`, `GET /ingest/manifest/reconcile`; `reconciliationShowsZeroDriftAndCatchesRealDrift` proves it also finds drift |
| A full re-index with a different embedding model works on the sample set | Met | `ReindexService` (one transaction, new `vector(N)` table, HNSW index rebuilt); automatic at startup when the model or size changes, or `POST /ingest/reindex`; `fullReindexWithADifferentEmbeddingModelWorksOnTheSampleSet` (768 to 384), `failedReindexLeavesTheOldIndexIntact` |

Added: `EmbeddingSettings`, `ManifestEntry`, `DriftReport`, `ReindexService`, `ReindexResult`, `ManifestController`, `scripts/reconcile.ps1`, `scripts/reconcile.sql`, 1 unit test and 6 integration tests. 67 of 67 tests pass.
