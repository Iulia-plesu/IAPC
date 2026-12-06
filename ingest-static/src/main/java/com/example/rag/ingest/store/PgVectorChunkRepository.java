package com.example.rag.ingest.store;

import com.example.rag.ingest.config.EmbeddingSettings;
import com.example.rag.ingest.model.Chunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.PostConstruct;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Stores chunks through Spring AI's {@link VectorStore} (which calls the embedding model)
 * and uses plain SQL on the vector_store table for lookups on the metadata.
 */
@Repository
public class PgVectorChunkRepository implements ChunkRepository {

    private static final Logger log = LoggerFactory.getLogger(PgVectorChunkRepository.class);
    private static final int BATCH_SIZE = 50;
    /** Version as an integer, or NULL when it is missing or not a number (such rows are orphans). */
    private static final String VERSION =
            "CASE WHEN metadata->>'version' ~ '^[0-9]+$' THEN (metadata->>'version')::integer END";

    /** Two-int advisory lock key held shared by every write and exclusively by a re-index. */
    static final String SHARED_INDEX_LOCK = "SELECT pg_advisory_xact_lock_shared(4242, 1)";
    static final String EXCLUSIVE_INDEX_LOCK = "SELECT pg_advisory_xact_lock(4242, 1)";

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbc;
    private final EmbeddingSettings embedding;

    public PgVectorChunkRepository(VectorStore vectorStore, JdbcTemplate jdbc, EmbeddingSettings embedding) {
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
        this.embedding = embedding;
    }

    /** Task 4: one manifest row per document, written in the same transaction as its chunks. */
    @PostConstruct
    void createManifestTable() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS ingest_manifest (
                    doc_id               text PRIMARY KEY,
                    source               text NOT NULL,
                    checksum             text NOT NULL,
                    version              integer NOT NULL,
                    embedding_model      text NOT NULL,
                    embedding_dimensions integer NOT NULL,
                    chunk_count          integer NOT NULL,
                    ingested_at          timestamptz NOT NULL,
                    indexed_at           timestamptz NOT NULL
                )""");
    }

    @Override
    public boolean existsByDocIdAndChecksum(String docId, String checksum) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE metadata->>'doc_id' = ? AND metadata->>'checksum' = ?",
                Long.class, docId, checksum);
        return count != null && count > 0;
    }

    @Override
    public boolean existsByDocId(String docId) {
        return countByDocId(docId) > 0;
    }

    @Override
    public int latestVersionByDocId(String docId) {
        Integer version = jdbc.queryForObject(
                "SELECT COALESCE(MAX((metadata->>'version')::integer), 0) "
                        + "FROM vector_store WHERE metadata->>'doc_id' = ?",
                Integer.class, docId);
        return version == null ? 0 : version;
    }

    @Override
    @Transactional
    public void saveAll(List<Chunk> chunks) {
        jdbc.query(SHARED_INDEX_LOCK, rs -> null);
        chunks.stream().map(Chunk::docId).distinct().sorted().forEach(this::lockDocument);
        addChunks(chunks);
        log.info("Stored {} chunks", chunks.size());
    }

    /**
     * Stores {@code chunks} as the only content of {@code docId}, in one transaction:
     * the new chunks are inserted, then every chunk of the document with another checksum is
     * deleted. Readers see either the old version or the new one, never both and never nothing.
     * If embedding, insert or delete fails, the transaction rolls back and the old version stays.
     * Used for new documents too, so a crash in the middle never leaves a half-stored document.
     */
    @Override
    @Transactional
    public void replaceDocument(String docId, List<Chunk> chunks) {
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("Cannot replace a document with no chunks");
        }
        String checksum = chunks.get(0).checksum();
        if (chunks.stream().anyMatch(chunk ->
                !chunk.docId().equals(docId) || !chunk.checksum().equals(checksum))) {
            throw new IllegalArgumentException("Replacement chunks must share the document id and checksum");
        }

        // Two writers of the same document (startup scan and a REST call, or two instances)
        // run one after the other, so the second one's delete sees the first one's rows.
        jdbc.query(SHARED_INDEX_LOCK, rs -> null);
        lockDocument(docId);
        addChunks(chunks);
        int deleted = jdbc.update(
                "DELETE FROM vector_store WHERE metadata->>'doc_id' = ? "
                        + "AND metadata->>'checksum' IS DISTINCT FROM ?",
                docId, checksum);
        Chunk first = chunks.get(0);
        jdbc.update("""
                INSERT INTO ingest_manifest (doc_id, source, checksum, version, embedding_model,
                                             embedding_dimensions, chunk_count, ingested_at, indexed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now(), now())
                ON CONFLICT (doc_id) DO UPDATE SET source = EXCLUDED.source, checksum = EXCLUDED.checksum,
                    version = EXCLUDED.version, embedding_model = EXCLUDED.embedding_model,
                    embedding_dimensions = EXCLUDED.embedding_dimensions, chunk_count = EXCLUDED.chunk_count,
                    ingested_at = EXCLUDED.ingested_at, indexed_at = EXCLUDED.indexed_at""",
                docId, first.source(), checksum, first.version(), embedding.model(), embedding.dimensions(),
                chunks.size());
        log.info("Atomically stored {} with checksum {} ({} chunks, {} old chunks removed)",
                docId, checksum, chunks.size(), deleted);
    }

    /** Transaction-scoped PostgreSQL lock on one document, released at commit or rollback. */
    private void lockDocument(String docId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, docId);
    }

    private void addChunks(List<Chunk> chunks) {
        List<Document> batch = new ArrayList<>(BATCH_SIZE);
        for (Chunk chunk : chunks) {
            batch.add(Document.builder()
                    .id(chunk.id())
                    .text(chunk.text())
                    .metadata(chunk.metadata(embedding.model()))
                    .build());
            if (batch.size() == BATCH_SIZE) {
                vectorStore.add(List.copyOf(batch));
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            vectorStore.add(List.copyOf(batch));
        }
    }

    @Override
    public int deleteByDocId(String docId) {
        jdbc.update("DELETE FROM ingest_manifest WHERE doc_id = ?", docId);
        int deleted = jdbc.update("DELETE FROM vector_store WHERE metadata->>'doc_id' = ?", docId);
        log.info("Deleted {} chunks of {}", deleted, docId);
        return deleted;
    }

    @Override
    @Transactional
    public int deleteDocument(String docId) {
        jdbc.query(SHARED_INDEX_LOCK, rs -> null);
        lockDocument(docId);
        int deleted = jdbc.update("DELETE FROM vector_store WHERE metadata->>'doc_id' = ?", docId);
        jdbc.update("DELETE FROM ingest_manifest WHERE doc_id = ?", docId);
        log.info("Deleted document {} ({} chunks)", docId, deleted);
        return deleted;
    }

    @Override
    public Optional<String> sourceOf(String docId) {
        return jdbc.queryForList("SELECT metadata->>'source' FROM vector_store WHERE metadata->>'doc_id' = ? LIMIT 1",
                String.class, docId).stream().findFirst();
    }

    @Override
    public List<DocumentSummary> documents() {
        return jdbc.query("SELECT metadata->>'doc_id', MIN(metadata->>'source'), MAX(" + VERSION + "), "
                        + "MIN(metadata->>'checksum'), COUNT(*) FROM vector_store "
                        + "WHERE metadata->>'doc_id' IS NOT NULL GROUP BY 1 ORDER BY 2",
                (rs, i) -> new DocumentSummary(rs.getString(1), rs.getString(2), rs.getInt(3),
                        rs.getString(4), rs.getLong(5)));
    }

    @Override
    public OrphanReport orphanCheck() {
        String missingMetadata = "NOT jsonb_exists_all(s.metadata::jsonb, "
                + "ARRAY['doc_id','version','source','page','chunk_index','checksum'])";
        String missingEmbedding = "s.embedding IS NULL";
        String stale = "(" + VERSION.replace("metadata", "s.metadata") + ") < l.latest";
        OrphanReport report = jdbc.queryForObject(
                "WITH latest AS (SELECT metadata->>'doc_id' AS doc_id, MAX(" + VERSION + ") AS latest "
                        + "FROM vector_store WHERE metadata->>'doc_id' IS NOT NULL GROUP BY 1) "
                        + "SELECT COUNT(*), "
                        + "COUNT(*) FILTER (WHERE " + missingMetadata + "), "
                        + "COUNT(*) FILTER (WHERE " + missingEmbedding + "), "
                        + "COUNT(*) FILTER (WHERE " + stale + "), "
                        + "COUNT(*) FILTER (WHERE " + missingMetadata + " OR " + missingEmbedding + " OR " + stale + ") "
                        + "FROM vector_store s LEFT JOIN latest l ON l.doc_id = s.metadata->>'doc_id'",
                (rs, i) -> new OrphanReport(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)));
        if (report.clean()) {
            log.info("Orphan check: {} vectors, no orphans", report.totalVectors());
        } else {
            log.warn("Orphan check: {} orphaned vectors out of {} ({} missing metadata, {} missing embedding, {} stale versions)",
                    report.orphanVectors(), report.totalVectors(), report.missingMetadata(),
                    report.missingEmbedding(), report.staleVersions());
        }
        return report;
    }

    // ---------------- Task 4: manifest ----------------

    @Override
    public List<ManifestEntry> manifest() {
        return jdbc.query("SELECT * FROM ingest_manifest ORDER BY source", (rs, i) -> new ManifestEntry(
                rs.getString("doc_id"), rs.getString("source"), rs.getString("checksum"), rs.getInt("version"),
                rs.getString("embedding_model"), rs.getInt("embedding_dimensions"), rs.getInt("chunk_count"),
                rs.getObject("ingested_at", OffsetDateTime.class), rs.getObject("indexed_at", OffsetDateTime.class)));
    }

    @Override
    public Optional<ManifestEntry> manifestEntry(String docId) {
        return manifest().stream().filter(e -> e.docId().equals(docId)).findFirst();
    }

    /**
     * Writes the manifest row of a document that is in the vector store but not in the manifest
     * (stored before the manifest existed). Only a consistent document (one checksum) qualifies.
     */
    @Override
    @Transactional
    public boolean backfillManifest(String docId) {
        jdbc.query(SHARED_INDEX_LOCK, rs -> null);
        lockDocument(docId);
        int inserted = jdbc.update("""
                INSERT INTO ingest_manifest (doc_id, source, checksum, version, embedding_model,
                                             embedding_dimensions, chunk_count, ingested_at, indexed_at)
                SELECT metadata->>'doc_id', MIN(metadata->>'source'), MIN(metadata->>'checksum'), MAX(%s),
                       MIN(metadata->>'embedding_model'), ?, COUNT(*), now(), now()
                FROM vector_store WHERE metadata->>'doc_id' = ?
                GROUP BY 1
                HAVING COUNT(DISTINCT metadata->>'checksum') = 1 AND COUNT(DISTINCT metadata->>'embedding_model') = 1
                ON CONFLICT (doc_id) DO NOTHING""".formatted(VERSION), vectorDimensions(), docId);
        if (inserted > 0) {
            log.info("Manifest entry written for {} (stored before the manifest existed)", docId);
        }
        return inserted > 0;
    }

    /** Size of the vector_store.embedding column (pgvector keeps it in atttypmod). */
    @Override
    public int vectorDimensions() {
        Integer dims = jdbc.queryForObject("SELECT atttypmod FROM pg_attribute "
                + "WHERE attrelid = 'vector_store'::regclass AND attname = 'embedding'", Integer.class);
        return dims == null ? -1 : dims;
    }

    @Override
    public DriftReport reconcile() {
        int dims = vectorDimensions();
        List<DriftReport.Drift> drift = new ArrayList<>();
        int[] counts = new int[2];
        jdbc.query("""
                WITH v AS (
                    SELECT metadata->>'doc_id' AS doc_id, MIN(metadata->>'source') AS source, COUNT(*) AS chunks,
                           COUNT(DISTINCT metadata->>'checksum') AS checksums, MIN(metadata->>'checksum') AS checksum,
                           COUNT(DISTINCT metadata->>'version') AS versions, MAX(%s) AS version,
                           COUNT(DISTINCT metadata->>'embedding_model') AS models,
                           MIN(metadata->>'embedding_model') AS model
                    FROM vector_store WHERE metadata->>'doc_id' IS NOT NULL GROUP BY 1)
                SELECT m.doc_id AS m_doc, v.doc_id AS v_doc, COALESCE(m.source, v.source) AS source,
                       m.checksum AS m_checksum, m.version AS m_version, m.embedding_model AS m_model,
                       m.embedding_dimensions AS m_dims, m.chunk_count AS m_chunks,
                       v.chunks AS v_chunks, v.checksums AS v_checksums, v.checksum AS v_checksum,
                       v.versions AS v_versions, v.version AS v_version, v.models AS v_models, v.model AS v_model
                FROM ingest_manifest m FULL OUTER JOIN v ON v.doc_id = m.doc_id
                ORDER BY 3""".formatted(VERSION), rs -> {
            String mDoc = rs.getString("m_doc");
            String vDoc = rs.getString("v_doc");
            String source = rs.getString("source");
            if (mDoc != null) {
                counts[0]++;
            }
            if (vDoc == null) {
                drift.add(new DriftReport.Drift(mDoc, source, "MISSING_IN_VECTOR_STORE",
                        rs.getInt("m_chunks") + " chunks", "0 chunks"));
                return;
            }
            counts[1]++;
            if (mDoc == null) {
                drift.add(new DriftReport.Drift(vDoc, source, "MISSING_IN_MANIFEST",
                        "no entry", rs.getLong("v_chunks") + " chunks"));
                return;
            }
            check(drift, mDoc, source, "CHUNK_COUNT", rs.getInt("m_chunks"), rs.getLong("v_chunks"), 1);
            check(drift, mDoc, source, "CHECKSUM", rs.getString("m_checksum"), rs.getString("v_checksum"),
                    rs.getInt("v_checksums"));
            check(drift, mDoc, source, "VERSION", rs.getInt("m_version"), rs.getInt("v_version"),
                    rs.getInt("v_versions"));
            check(drift, mDoc, source, "EMBEDDING_MODEL", rs.getString("m_model"), rs.getString("v_model"),
                    rs.getInt("v_models"));
            check(drift, mDoc, source, "EMBEDDING_DIMENSIONS", rs.getInt("m_dims"), dims, 1);
        });
        Long noDocId = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE metadata->>'doc_id' IS NULL", Long.class);
        if (noDocId != null && noDocId > 0) {
            drift.add(new DriftReport.Drift(null, null, "NO_DOC_ID", "-", noDocId + " chunks without doc_id"));
        }
        DriftReport report = new DriftReport(counts[0], counts[1], dims, List.copyOf(drift));
        if (report.ok()) {
            log.info("Reconciliation: manifest and vector store agree ({} documents, 0 drift)", counts[0]);
        } else {
            log.warn("Reconciliation: {} drift(s) between manifest and vector store: {}", report.driftCount(), drift);
        }
        return report;
    }

    /** Adds a drift line when the values differ or the vector store holds several distinct values. */
    private static void check(List<DriftReport.Drift> drift, String docId, String source, String problem,
                              Object manifest, Object vectorStore, long distinctInVectorStore) {
        if (distinctInVectorStore > 1) {
            drift.add(new DriftReport.Drift(docId, source, problem, String.valueOf(manifest),
                    distinctInVectorStore + " different values"));
        } else if (!Objects.equals(String.valueOf(manifest), String.valueOf(vectorStore))) {
            drift.add(new DriftReport.Drift(docId, source, problem, String.valueOf(manifest), String.valueOf(vectorStore)));
        }
    }

    @Override
    public long countByDocId(String docId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE metadata->>'doc_id' = ?", Long.class, docId);
        return count == null ? 0 : count;
    }

    @Override
    public List<StoredChunk> sample(int count) {
        return jdbc.query(
                "SELECT id::text, content, metadata::text FROM vector_store ORDER BY random() LIMIT ?",
                (rs, i) -> new StoredChunk(rs.getString(1), rs.getString(2), rs.getString(3)),
                count);
    }
}
