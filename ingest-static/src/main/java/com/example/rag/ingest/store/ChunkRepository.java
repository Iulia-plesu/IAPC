package com.example.rag.ingest.store;

import com.example.rag.ingest.model.Chunk;

import java.util.List;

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

    long countByDocId(String docId);

    /** Random chunks, for the manual "no garbled text" check. */
    List<StoredChunk> sample(int count);
}
