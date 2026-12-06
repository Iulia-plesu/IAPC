package com.example.rag.ingest.service;

import com.example.rag.ingest.store.OrphanReport;

/**
 * Outcome of deleting one document.
 *
 * @param deletedChunks   rows removed
 * @param remainingChunks rows still carrying this doc_id after the delete (always 0 on success)
 * @param orphanCheck     orphan check over the whole table, run after the delete
 */
public record DeleteResult(String docId, String source, Status status, int deletedChunks,
                           long remainingChunks, OrphanReport orphanCheck, String message) {

    public enum Status {
        /** All chunks of the document were removed. */
        DELETED,
        /** No chunk has this doc_id; nothing was changed. */
        NOT_FOUND
    }
}
