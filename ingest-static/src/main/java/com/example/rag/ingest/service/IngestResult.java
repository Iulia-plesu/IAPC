package com.example.rag.ingest.service;

/** Outcome of ingesting one file. */
public record IngestResult(String docId, String source, Status status, int chunks, String message) {

    public enum Status {
        /** New document: chunks were embedded and stored. */
        INGESTED,
        /** Same path and same checksum as a stored document: nothing to do. */
        SKIPPED_UNCHANGED,
        /** Existing document was atomically replaced with a new checksum. */
        UPDATED,
        /** The file could not be ingested; see message. Other files are not affected. */
        FAILED
    }
}
