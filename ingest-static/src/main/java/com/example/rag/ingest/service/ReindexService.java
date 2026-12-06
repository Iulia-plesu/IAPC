package com.example.rag.ingest.service;

import com.example.rag.ingest.config.EmbeddingSettings;
import com.example.rag.ingest.store.ChunkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.TokenCountBatchingStrategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Task 4: full re-index with another embedding model.
 *
 * <p>Every stored chunk (same id, text and metadata) is embedded again with the configured model
 * into a new table sized for that model, then the new table replaces vector_store and the manifest
 * is updated. All of it runs in one PostgreSQL transaction (DDL included), holding the index lock
 * exclusively so no ingest or delete runs in between: until the commit, queries use the old index;
 * if anything fails, nothing changes.
 *
 * <p>Re-embedding the stored chunks (not re-parsing the PDFs) keeps every chunk and every count
 * identical, so the reconciliation after a re-index must show zero drift.
 */
@Service
public class ReindexService {

    private static final Logger log = LoggerFactory.getLogger(ReindexService.class);
    /** Same names and settings as Spring AI's PgVectorStore (index-type HNSW, COSINE_DISTANCE). */
    static final String INDEX_NAME = "spring_ai_vector_index";
    private static final String STAGING = "vector_store_reindex";
    private static final String VERSION =
            "CASE WHEN metadata->>'version' ~ '^[0-9]+$' THEN (metadata->>'version')::integer END";

    private final JdbcTemplate jdbc;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingSettings settings;
    private final ChunkRepository repository;
    private final TransactionTemplate transaction;

    public ReindexService(JdbcTemplate jdbc, EmbeddingModel embeddingModel, EmbeddingSettings settings,
                          ChunkRepository repository, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.settings = settings;
        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Why the stored vectors do not match the configured model, or empty when they do. */
    public Optional<String> reindexReason() {
        int dims = repository.vectorDimensions();
        if (dims != settings.dimensions()) {
            return Optional.of("the vector column has " + dims + " dimensions, but " + settings.model()
                    + " is configured with " + settings.dimensions());
        }
        TreeSet<String> models = storedModels();
        models.remove(settings.model());
        if (!models.isEmpty()) {
            return Optional.of("stored vectors were made with " + models + ", the configured model is " + settings.model());
        }
        return Optional.empty();
    }

    public ReindexResult reindex() {
        long start = System.currentTimeMillis();
        log.info("Full re-index with {} ({} dimensions) started", settings.model(), settings.dimensions());
        ReindexResult result = transaction.execute(status -> rebuild());
        long ms = System.currentTimeMillis() - start;
        ReindexResult done = new ReindexResult(result.documents(), result.chunks(), result.previousModels(),
                result.previousDimensions(), result.model(), result.dimensions(), ms, repository.reconcile());
        log.info("Full re-index done: {} documents, {} chunks, {} ({} dims) -> {} ({} dims) in {} ms; drift: {}",
                done.documents(), done.chunks(), done.previousModels(), done.previousDimensions(),
                done.model(), done.dimensions(), ms, done.reconciliation().driftCount());
        return done;
    }

    private ReindexResult rebuild() {
        jdbc.query("SELECT pg_advisory_xact_lock(4242, 1)", rs -> null);
        int previousDimensions = repository.vectorDimensions();
        List<String> previousModels = List.copyOf(storedModels());
        int dims = settings.dimensions();

        List<Document> documents = jdbc.query("SELECT id::text, content, metadata::text FROM vector_store",
                (rs, i) -> Document.builder().id(rs.getString(1)).text(rs.getString(2))
                        .metadata(Map.of("raw", rs.getString(3))).build());

        jdbc.execute("DROP TABLE IF EXISTS " + STAGING);
        jdbc.execute("CREATE TABLE " + STAGING + " (id uuid DEFAULT uuid_generate_v4() PRIMARY KEY, "
                + "content text, metadata json, embedding vector(" + dims + "))");

        int batchSize = 16;
        for (int from = 0; from < documents.size(); from += batchSize) {
            List<Document> batch = documents.subList(from, Math.min(from + batchSize, documents.size()));
            List<float[]> vectors = embeddingModel.embed(batch, EmbeddingOptions.builder().build(),
                    new TokenCountBatchingStrategy());
            List<Object[]> rows = new ArrayList<>(batch.size());
            for (int i = 0; i < batch.size(); i++) {
                float[] v = vectors.get(i);
                if (v.length != dims) {
                    throw new IllegalStateException("Model " + settings.model() + " returned " + v.length
                            + "-dimensional vectors, but EMBEDDING_DIMENSIONS is " + dims + "; set it to " + v.length);
                }
                Document d = batch.get(i);
                rows.add(new Object[]{d.getId(), d.getText(), d.getMetadata().get("raw"), settings.model(), toLiteral(v)});
            }
            jdbc.batchUpdate("INSERT INTO " + STAGING + " (id, content, metadata, embedding) VALUES "
                    + "(?::uuid, ?, jsonb_set(?::jsonb, '{embedding_model}', to_jsonb(?::text))::json, ?::vector)", rows);
        }

        // Swap: until the commit, readers keep using the old table.
        jdbc.execute("DROP TABLE vector_store");
        jdbc.execute("ALTER TABLE " + STAGING + " RENAME TO vector_store");
        jdbc.execute("ALTER INDEX " + STAGING + "_pkey RENAME TO vector_store_pkey");
        jdbc.execute("CREATE INDEX " + INDEX_NAME + " ON vector_store USING hnsw (embedding vector_cosine_ops)");

        // Manifest: new model, dimensions and index time; content fields of existing entries are kept,
        // so a real content drift would still show up in the reconciliation.
        jdbc.update("""
                INSERT INTO ingest_manifest (doc_id, source, checksum, version, embedding_model,
                                             embedding_dimensions, chunk_count, ingested_at, indexed_at)
                SELECT metadata->>'doc_id', MIN(metadata->>'source'), MIN(metadata->>'checksum'), MAX(%s),
                       ?, ?, COUNT(*), now(), now()
                FROM vector_store WHERE metadata->>'doc_id' IS NOT NULL GROUP BY 1
                ON CONFLICT (doc_id) DO UPDATE SET embedding_model = EXCLUDED.embedding_model,
                    embedding_dimensions = EXCLUDED.embedding_dimensions, indexed_at = EXCLUDED.indexed_at"""
                .formatted(VERSION), settings.model(), dims);

        Integer docs = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT metadata->>'doc_id') FROM vector_store", Integer.class);
        return new ReindexResult(docs == null ? 0 : docs, documents.size(), previousModels, previousDimensions,
                settings.model(), dims, 0, null);
    }

    private TreeSet<String> storedModels() {
        TreeSet<String> models = new TreeSet<>(jdbc.queryForList(
                "SELECT DISTINCT metadata->>'embedding_model' FROM vector_store "
                        + "WHERE metadata->>'embedding_model' IS NOT NULL", String.class));
        models.addAll(jdbc.queryForList("SELECT DISTINCT embedding_model FROM ingest_manifest", String.class));
        return models;
    }

    private static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 8).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
