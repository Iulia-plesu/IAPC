package com.example.rag.ingest.store;

import com.example.rag.ingest.model.Chunk;

import java.util.List;
import java.util.Optional;

/** Storage port for chunks. The real implementation uses pgvector; tests use a map. */
public interface ChunkRepository {

    boolean existsByDocIdAndChecksum(String docId, String checksum);

    boolean existsByDocId(String docId);

    int latestVersionByDocId(String docId);

    /** Embeds and stores the chunks in one transaction. Chunks with the same id overwrite each other. */
    void saveAll(List<Chunk> chunks);

    /**
     * Stores the chunks as the only version of the document: inserts them and removes chunks with
     * any other checksum, as one atomic operation. Used for new and for changed documents.
     */
    void replaceDocument(String docId, List<Chunk> chunks);

    /** Removes every chunk of a document. */
    int deleteByDocId(String docId);

    /**
     * Removes every chunk of a document in one transaction, under the same per-document lock as
     * ingestion, so a delete never interleaves with an update of the same document.
     *
     * @return the number of chunks removed (0 if the document does not exist)
     */
    int deleteDocument(String docId);

    /** The source file name stored with the document's chunks, if the document exists. */
    Optional<String> sourceOf(String docId);

    /** Every stored document, one line per doc_id. */
    List<DocumentSummary> documents();

    /** Looks for vectors that no document owns any more. See {@link OrphanReport}. */
    OrphanReport orphanCheck();

    long countByDocId(String docId);

    /** Random chunks, for the manual "no garbled text" check. */
    List<StoredChunk> sample(int count);

    // ---------------- Task 4 ----------------

    /** Every manifest entry, ordered by source. */
    List<ManifestEntry> manifest();

    Optional<ManifestEntry> manifestEntry(String docId);

    /** Writes a missing manifest entry from the stored chunks of a consistent document. */
    boolean backfillManifest(String docId);

    /** Size of the stored vectors. */
    int vectorDimensions();

    /** Compares the manifest with what the vector store really holds. */
    DriftReport reconcile();
}
