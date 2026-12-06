package com.example.rag.ingest.store;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Result of reconciling the manifest with the vector store.
 *
 * @param vectorDimensions size of the vector_store.embedding column
 * @param drift            one line per difference; empty when both agree
 */
public record DriftReport(int documentsInManifest, int documentsInVectorStore, int vectorDimensions,
                          List<Drift> drift) {

    @JsonProperty("driftCount")
    public int driftCount() {
        return drift.size();
    }

    @JsonProperty("ok")
    public boolean ok() {
        return drift.isEmpty();
    }

    /**
     * One difference. Problems: MISSING_IN_VECTOR_STORE, MISSING_IN_MANIFEST, CHUNK_COUNT,
     * CHECKSUM, VERSION, EMBEDDING_MODEL, EMBEDDING_DIMENSIONS, NO_DOC_ID.
     */
    public record Drift(String docId, String source, String problem, String manifest, String vectorStore) {
    }
}
