package com.example.rag.ingest.store;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Result of the orphan check over the whole vector_store table.
 *
 * <p>An orphaned vector is a row that no document owns any more, so a delete by doc_id would
 * never reach it and queries could still return it:
 * <ul>
 *   <li>{@code missingMetadata}: a row without one of doc_id, version, source, page, chunk_index, checksum;</li>
 *   <li>{@code missingEmbedding}: a row without a vector;</li>
 *   <li>{@code staleVersions}: a row of an older version of a document that has a newer one
 *       (left behind by an interrupted, non-atomic update).</li>
 * </ul>
 * {@code orphanVectors} counts each such row once, even if it has several problems.
 */
public record OrphanReport(long totalVectors, long missingMetadata, long missingEmbedding,
                           long staleVersions, long orphanVectors) {

    @JsonProperty("clean")
    public boolean clean() {
        return orphanVectors == 0;
    }
}
