package com.example.rag.ingest.store;

import java.time.OffsetDateTime;

/**
 * One row of the ingest_manifest table: what the vector store should hold for a document.
 *
 * @param ingestedAt when this version of the content was stored
 * @param indexedAt  when its vectors were last computed (changes on a re-index)
 */
public record ManifestEntry(String docId, String source, String checksum, int version,
                            String embeddingModel, int embeddingDimensions, int chunkCount,
                            OffsetDateTime ingestedAt, OffsetDateTime indexedAt) {
}
