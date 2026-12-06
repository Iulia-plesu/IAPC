package com.example.rag.ingest.service;

import com.example.rag.ingest.store.DriftReport;

import java.util.List;

/**
 * Outcome of a full re-index.
 *
 * @param previousModels     embedding models found in the store before the re-index
 * @param reconciliation     manifest versus vector store, checked after the re-index
 */
public record ReindexResult(int documents, int chunks, List<String> previousModels, int previousDimensions,
                            String model, int dimensions, long durationMs, DriftReport reconciliation) {
}
