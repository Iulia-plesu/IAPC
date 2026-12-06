package com.example.rag.ingest.store;

/** One stored document: what {@code GET /ingest/documents} lists. */
public record DocumentSummary(String docId, String source, int version, String checksum, long chunks) {
}
