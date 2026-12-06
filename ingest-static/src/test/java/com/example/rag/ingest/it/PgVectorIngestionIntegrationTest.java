package com.example.rag.ingest.it;

import com.example.rag.ingest.IngestException;
import com.example.rag.ingest.chunk.StructureAwareChunker;
import com.example.rag.ingest.model.Chunk;
import com.example.rag.ingest.model.DocumentIdentity;
import com.example.rag.ingest.pdf.PdfPageExtractor;
import com.example.rag.ingest.service.DeleteResult;
import com.example.rag.ingest.service.DeletionService;
import com.example.rag.ingest.service.IngestResult;
import com.example.rag.ingest.service.IngestResult.Status;
import com.example.rag.ingest.service.IngestionService;
import com.example.rag.ingest.service.ReindexResult;
import com.example.rag.ingest.service.ReindexService;
import com.example.rag.ingest.store.ChunkRepository;
import com.example.rag.ingest.store.DriftReport;
import com.example.rag.ingest.store.ManifestEntry;
import com.example.rag.ingest.store.OrphanReport;
import com.example.rag.ingest.support.PdfTestFiles;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tasks 1, 2, 3 and 4 against a real PostgreSQL + pgvector database, through the real Spring wiring
 * (PgVectorStore, transactions). Only the embedding model is replaced by {@link FakeEmbeddingModel}.
 *
 * <p>Database: the {@code IT_DB_URL}, {@code IT_DB_USER}, {@code IT_DB_PASSWORD} environment
 * variables if set (the database needs the vector, hstore and uuid-ossp extensions), otherwise a
 * {@code pgvector/pgvector:pg16} container started with Docker. Skipped when neither is available.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "eureka.client.enabled=false",
                "spring.cloud.discovery.enabled=false",
                "spring.ai.model.embedding=none",
                "spring.ai.model.chat=none",
                "spring.ai.vectorstore.pgvector.initialize-schema=true",
                "spring.ai.vectorstore.pgvector.dimensions=" + FakeEmbeddingModel.DIMENSIONS,
                "app.ingest.on-startup=false",
                "app.chunk.size=200",
                "app.chunk.overlap=20"
        })
@EnabledIf("databaseAvailable")
class PgVectorIngestionIntegrationTest {

    private static final String SAMPLES = "sample-policy.pdf,sample-tables.pdf,sample-two-columns.pdf";
    private static final Path RESOURCES = createTempDir();
    private static PostgreSQLContainer container;

    @TestConfiguration
    static class FakeEmbeddingConfig {
        @Bean
        @Primary
        FakeEmbeddingModel fakeEmbeddingModel() {
            return new FakeEmbeddingModel();
        }
    }

    @Autowired
    IngestionService service;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    EmbeddingModel embeddingModel;
    @Autowired
    DeletionService deletion;
    @Autowired
    VectorStore vectorStore;
    @Autowired
    ReindexService reindex;
    @Autowired
    ChunkRepository repository;

    private final StructureAwareChunker chunker = new StructureAwareChunker(200, 20);
    private final PdfPageExtractor extractor = new PdfPageExtractor();

    static boolean databaseAvailable() {
        return System.getenv("IT_DB_URL") != null || DockerClientFactory.instance().isDockerAvailable();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (System.getenv("IT_DB_URL") != null) {
            registry.add("spring.datasource.url", () -> System.getenv("IT_DB_URL"));
            registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("IT_DB_USER", "rag"));
            registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("IT_DB_PASSWORD", ""));
        } else {
            container = new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg16")
                    .asCompatibleSubstituteFor("postgres"));
            container.start();
            registry.add("spring.datasource.url", container::getJdbcUrl);
            registry.add("spring.datasource.username", container::getUsername);
            registry.add("spring.datasource.password", container::getPassword);
        }
        registry.add("app.resources.path", RESOURCES::toString);
    }

    @AfterAll
    static void stopContainer() {
        if (container != null) {
            container.stop();
        }
    }

    @BeforeEach
    void cleanState() throws IOException {
        fake().reset();
        if (repository.vectorDimensions() != FakeEmbeddingModel.DIMENSIONS) {
            reindex.reindex(); // a re-index test switched the model: back to 768 dimensions
        }
        jdbc.update("DELETE FROM vector_store");
        jdbc.update("DELETE FROM ingest_manifest");
        try (Stream<Path> files = Files.list(RESOURCES)) {
            for (Path f : files.toList()) {
                Files.delete(f);
            }
        }
    }

    // ---------------- Task 1 ----------------

    @Test
    void sampleSetIsIngestedEndToEndWithFullMetadataOnEveryChunk() throws IOException {
        copySamples();

        List<IngestResult> results = service.ingestAll();

        assertThat(results).hasSize(3).allSatisfy(r -> assertThat(r.status()).isEqualTo(Status.INGESTED));
        for (IngestResult r : results) {
            assertThat(countRows(r.docId())).isEqualTo(r.chunks()).isEqualTo(expectedChunks(r.source()));
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT metadata->>'doc_id' AS doc_id, metadata->>'version' AS version, metadata->>'source' AS source, "
                        + "metadata->>'page' AS page, metadata->>'chunk_index' AS chunk_index, "
                        + "metadata->>'checksum' AS checksum, content, embedding IS NOT NULL AS embedded FROM vector_store");
        assertThat(rows).hasSize(results.stream().mapToInt(IngestResult::chunks).sum());
        assertThat(rows).allSatisfy(row -> {
            for (String key : List.of("doc_id", "version", "source", "page", "chunk_index", "checksum")) {
                assertThat(row.get(key)).as(key).isNotNull();
            }
            assertThat((String) row.get("content")).isNotBlank();
            assertThat(row.get("embedded")).isEqualTo(true);
        });
        // tables keep their columns, multi-column text keeps its sentences together
        assertThat(rows).anySatisfy(row -> assertThat((String) row.get("content"))
                .contains("Category 1 | 3 | Team A | $1.50"));
        assertThat(rows).anySatisfy(row -> assertThat((String) row.get("content"))
                .contains("Records must be kept for at least 3 years and reviewed every 2 months."));
    }

    @Test
    void reRunningTheSameFilesCreatesNoDuplicates() throws IOException {
        copySamples();
        service.ingestAll();
        int before = countAll();

        List<IngestResult> again = service.ingestAll();

        assertThat(again).allSatisfy(r -> assertThat(r.status()).isEqualTo(Status.SKIPPED_UNCHANGED));
        assertThat(countAll()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT metadata->>'doc_id', metadata->>'chunk_index' "
                + "FROM vector_store GROUP BY 1, 2 HAVING COUNT(*) > 1) d", Integer.class)).isZero();
    }

    // ---------------- Task 2 ----------------

    @Test
    void changedFileIsDetectedAndChunkCountAfterUpdateMatchesExpected() throws IOException {
        Path file = PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 2, "retention");
        IngestResult first = service.ingestByName("policy.pdf");
        String oldChecksum = DocumentIdentity.checksum(file);
        assertThat(service.ingestByName("policy.pdf").status()).isEqualTo(Status.SKIPPED_UNCHANGED);

        PdfTestFiles.longDocument(file, 4, "archive");
        String newChecksum = DocumentIdentity.checksum(file);
        int expected = expectedChunks("policy.pdf");
        assertThat(newChecksum).isNotEqualTo(oldChecksum);
        assertThat(expected).isNotEqualTo(first.chunks());

        IngestResult update = service.ingestByName("policy.pdf");

        assertThat(update.status()).isEqualTo(Status.UPDATED);
        assertThat(update.docId()).isEqualTo(first.docId());
        assertThat(update.chunks()).isEqualTo(expected);
        assertThat(countRows(first.docId())).isEqualTo(expected);
        assertThat(checksums(first.docId())).containsExactly(newChecksum);
        assertThat(jdbc.queryForList("SELECT DISTINCT metadata->>'version' FROM vector_store", String.class))
                .containsExactly("2");
        assertThat(service.ingestByName("policy.pdf").status()).isEqualTo(Status.SKIPPED_UNCHANGED);
        assertThat(countRows(first.docId())).isEqualTo(expected);
    }

    @Test
    void readersNeverSeeAMixOrAnEmptyResultDuringAnUpdate() throws Exception {
        Path file = PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 2, "retention");
        IngestResult first = service.ingestByName("policy.pdf");
        String oldChecksum = DocumentIdentity.checksum(file);
        PdfTestFiles.longDocument(file, 12, "archive"); // > 50 chunks: stored in several batches

        // At every embedding call of the update, compare what the writing transaction sees with
        // what another connection (a reader) sees at that moment.
        List<int[]> seen = Collections.synchronizedList(new ArrayList<>());
        List<Set<String>> readerChecksums = Collections.synchronizedList(new ArrayList<>());
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            fake().onCall = n -> {
                int insideTransaction = countRows(first.docId());
                try {
                    int outside = reader.submit(() -> countRows(first.docId())).get();
                    readerChecksums.add(reader.submit(() -> checksums(first.docId())).get());
                    seen.add(new int[]{insideTransaction, outside});
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
            IngestResult update = service.ingestByName("policy.pdf");
            assertThat(update.status()).isEqualTo(Status.UPDATED);
        } finally {
            reader.shutdownNow();
        }

        assertThat(seen).as("the update wrote rows before the last embedding call")
                .anySatisfy(s -> assertThat(s[0]).isGreaterThan(first.chunks()));
        assertThat(seen).allSatisfy(s -> assertThat(s[1]).isEqualTo(first.chunks()));
        assertThat(readerChecksums).allSatisfy(c -> assertThat(c).containsExactly(oldChecksum));
        assertThat(checksums(first.docId())).containsExactly(DocumentIdentity.checksum(file));
    }

    @Test
    void failureMidUpdateLeavesThePreviousVersionIntact() throws IOException {
        Path file = PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 2, "retention");
        IngestResult first = service.ingestByName("policy.pdf");
        List<Map<String, Object>> before = snapshot();
        PdfTestFiles.longDocument(file, 12, "archive");

        // fail once part of the new version has already been inserted in the transaction
        fake().onCall = n -> {
            if (countRows(first.docId()) > first.chunks()) {
                throw new IllegalStateException("Ollama went away");
            }
        };
        assertThatThrownBy(() -> service.ingestByName("policy.pdf"))
                .isInstanceOf(IngestException.class)
                .hasMessageContaining("previous chunks were retained");

        assertThat(snapshot()).isEqualTo(before);

        fake().reset();
        IngestResult retry = service.ingestByName("policy.pdf");
        assertThat(retry.status()).isEqualTo(Status.UPDATED);
        assertThat(countRows(first.docId())).isEqualTo(expectedChunks("policy.pdf")).isEqualTo(retry.chunks());
    }

    @Test
    void failureDuringFirstIngestStoresNothingAndCanBeRetried() throws IOException {
        PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 12, "retention");
        fake().onCall = n -> {
            if (countAll() > 0) {
                throw new IllegalStateException("Ollama went away");
            }
        };

        assertThatThrownBy(() -> service.ingestByName("policy.pdf"))
                .isInstanceOf(IngestException.class)
                .hasMessageContaining("nothing was stored");
        assertThat(countAll()).isZero();

        fake().reset();
        assertThat(service.ingestByName("policy.pdf").status()).isEqualTo(Status.INGESTED);
        assertThat(countAll()).isEqualTo(expectedChunks("policy.pdf"));
    }

    // ---------------- Task 3 ----------------

    @Test
    void deletingByDocIdRemovesAllItsChunksAndTheOrphanCheckReportsZero() throws IOException {
        copySamples();
        List<IngestResult> ingested = service.ingestAll();
        IngestResult tables = ingested.stream().filter(r -> r.source().equals("sample-tables.pdf")).findFirst().orElseThrow();
        int others = countAll() - tables.chunks();

        DeleteResult result = deletion.deleteByDocId(tables.docId());

        assertThat(result.status()).isEqualTo(DeleteResult.Status.DELETED);
        assertThat(result.deletedChunks()).isEqualTo(tables.chunks());
        assertThat(result.remainingChunks()).isZero();
        assertThat(countRows(tables.docId())).isZero();
        assertThat(countAll()).isEqualTo(others);
        assertThat(result.orphanCheck().orphanVectors()).isZero();
        assertThat(deletion.orphanCheck()).satisfies(report -> {
            assertThat(report.orphanVectors()).isZero();
            assertThat(report.totalVectors()).isEqualTo(others);
        });
    }

    @Test
    void aQueryAboutDeletedContentNoLongerReturnsIt() throws IOException {
        copySamples();
        List<IngestResult> ingested = service.ingestAll();
        String tablesDocId = ingested.stream().filter(r -> r.source().equals("sample-tables.pdf"))
                .findFirst().orElseThrow().docId();
        String query = jdbc.queryForObject("SELECT content FROM vector_store WHERE metadata->>'doc_id' = ? "
                + "AND content LIKE '%Category 1 | 3 | Team A%'", String.class, tablesDocId);

        List<Document> before = search(query);
        assertThat(before).isNotEmpty();
        assertThat(before.get(0).getMetadata().get("doc_id")).isEqualTo(tablesDocId);

        deletion.deleteByDocId(tablesDocId);

        List<Document> after = search(query);
        assertThat(after).isNotEmpty(); // the other documents still answer
        assertThat(after).allSatisfy(d -> {
            assertThat(d.getMetadata().get("doc_id")).isNotEqualTo(tablesDocId);
            assertThat(d.getText()).doesNotContain("Team A | $1.50");
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vector_store WHERE content LIKE '%Team A | $1.50%'",
                Integer.class)).isZero();
    }

    @Test
    void deletingANonExistentDocumentIsSafeAndReturnsAClearMessage() throws IOException {
        copySamples();
        service.ingestAll();
        List<Map<String, Object>> before = snapshot();

        DeleteResult result = deletion.deleteByDocId("doc-0000000000000000");

        assertThat(result.status()).isEqualTo(DeleteResult.Status.NOT_FOUND);
        assertThat(result.deletedChunks()).isZero();
        assertThat(result.message()).contains("No document with doc_id doc-0000000000000000 exists; nothing was deleted");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void deletingAnUpdatedDocumentRemovesEveryVersion() throws IOException {
        Path file = PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 2, "retention");
        IngestResult first = service.ingestByName("policy.pdf");
        PdfTestFiles.longDocument(file, 4, "archive");
        service.ingestByName("policy.pdf");

        DeleteResult result = deletion.deleteByName("policy.pdf");

        assertThat(result.docId()).isEqualTo(first.docId());
        assertThat(result.status()).isEqualTo(DeleteResult.Status.DELETED);
        assertThat(countAll()).isZero();
        assertThat(result.orphanCheck().totalVectors()).isZero();
    }

    @Test
    void orphanCheckFindsLeftoverVectors() throws IOException {
        copySamples();
        service.ingestAll();
        assertThat(deletion.orphanCheck().orphanVectors()).isZero();

        // 1: an old-version row next to the current version (an interrupted, non-atomic update)
        jdbc.update("INSERT INTO vector_store (id, content, metadata, embedding) "
                + "SELECT uuid_generate_v4(), content, jsonb_set(metadata::jsonb, '{version}', '0')::json, embedding "
                + "FROM vector_store WHERE metadata->>'source' = 'sample-policy.pdf' LIMIT 1");
        // 2: a row that no doc_id owns
        jdbc.update("INSERT INTO vector_store (id, content, metadata, embedding) "
                + "SELECT uuid_generate_v4(), content, (metadata::jsonb - 'doc_id')::json, embedding "
                + "FROM vector_store WHERE metadata->>'source' = 'sample-tables.pdf' LIMIT 1");

        OrphanReport report = deletion.orphanCheck();

        assertThat(report.staleVersions()).isEqualTo(1);
        assertThat(report.missingMetadata()).isEqualTo(1);
        assertThat(report.orphanVectors()).isEqualTo(2);
        assertThat(report.clean()).isFalse();
    }

    // ---------------- Task 4 ----------------

    @Test
    void manifestRecordsEveryFieldForEachDocument() throws IOException {
        copySamples();
        List<IngestResult> results = service.ingestAll();

        List<ManifestEntry> manifest = repository.manifest();

        assertThat(manifest).hasSize(3);
        for (IngestResult r : results) {
            ManifestEntry e = repository.manifestEntry(r.docId()).orElseThrow();
            assertThat(e.source()).isEqualTo(r.source());
            assertThat(e.checksum()).isEqualTo(DocumentIdentity.checksum(RESOURCES.resolve(r.source())));
            assertThat(e.version()).isEqualTo(1);
            assertThat(e.ingestedAt()).isNotNull();
            assertThat(e.indexedAt()).isNotNull();
            assertThat(e.embeddingModel()).isEqualTo(FakeEmbeddingModel.MODEL);
            assertThat(e.embeddingDimensions()).isEqualTo(768);
            assertThat(e.chunkCount()).isEqualTo(r.chunks()).isEqualTo(countRows(r.docId()));
        }
        assertThat(repository.reconcile().ok()).isTrue();
    }

    @Test
    void manifestFollowsUpdatesFailuresAndDeletes() throws IOException {
        Path file = PdfTestFiles.longDocument(RESOURCES.resolve("policy.pdf"), 2, "retention");
        IngestResult first = service.ingestByName("policy.pdf");
        ManifestEntry v1 = repository.manifestEntry(first.docId()).orElseThrow();

        PdfTestFiles.longDocument(file, 4, "archive");
        IngestResult update = service.ingestByName("policy.pdf");
        ManifestEntry v2 = repository.manifestEntry(first.docId()).orElseThrow();
        assertThat(v2.version()).isEqualTo(2);
        assertThat(v2.checksum()).isEqualTo(DocumentIdentity.checksum(file)).isNotEqualTo(v1.checksum());
        assertThat(v2.chunkCount()).isEqualTo(update.chunks()).isEqualTo(countRows(first.docId()));
        assertThat(v2.ingestedAt()).isAfterOrEqualTo(v1.ingestedAt());
        assertThat(repository.reconcile().ok()).isTrue();

        // a failed update changes neither the chunks nor the manifest
        PdfTestFiles.longDocument(file, 12, "changed again");
        fake().onCall = n -> {
            if (countRows(first.docId()) > update.chunks()) {
                throw new IllegalStateException("Ollama went away");
            }
        };
        assertThatThrownBy(() -> service.ingestByName("policy.pdf")).isInstanceOf(IngestException.class);
        fake().reset();
        assertThat(repository.manifestEntry(first.docId())).contains(v2);
        assertThat(repository.reconcile().ok()).isTrue();

        deletion.deleteByDocId(first.docId());
        assertThat(repository.manifestEntry(first.docId())).isEmpty();
        assertThat(repository.reconcile().ok()).isTrue();
    }

    @Test
    void reconciliationShowsZeroDriftAndCatchesRealDrift() throws IOException {
        copySamples();
        List<IngestResult> results = service.ingestAll();
        DriftReport clean = repository.reconcile();
        assertThat(clean.ok()).isTrue();
        assertThat(clean.driftCount()).isZero();
        assertThat(clean.documentsInManifest()).isEqualTo(3);
        assertThat(clean.documentsInVectorStore()).isEqualTo(3);

        String policy = docId(results, "sample-policy.pdf");
        String tables = docId(results, "sample-tables.pdf");
        jdbc.update("DELETE FROM vector_store WHERE id = (SELECT id FROM vector_store WHERE metadata->>'doc_id' = ? LIMIT 1)", policy);
        jdbc.update("DELETE FROM ingest_manifest WHERE doc_id = ?", tables);
        jdbc.update("INSERT INTO ingest_manifest SELECT 'doc-ghost', 'ghost.pdf', checksum, version, embedding_model, "
                + "embedding_dimensions, 3, ingested_at, indexed_at FROM ingest_manifest WHERE doc_id = ?", policy);

        DriftReport drift = repository.reconcile();

        assertThat(drift.ok()).isFalse();
        assertThat(drift.drift()).extracting(DriftReport.Drift::problem)
                .containsExactlyInAnyOrder("CHUNK_COUNT", "MISSING_IN_MANIFEST", "MISSING_IN_VECTOR_STORE");
    }

    @Test
    void anUnchangedDocumentWithoutManifestEntryGetsOneOnTheNextScan() throws IOException {
        copySamples();
        service.ingestAll();
        jdbc.update("DELETE FROM ingest_manifest"); // as after an upgrade from a version without manifest
        assertThat(repository.reconcile().driftCount()).isEqualTo(3);

        assertThat(service.ingestAll()).allSatisfy(r -> assertThat(r.status()).isEqualTo(Status.SKIPPED_UNCHANGED));

        assertThat(repository.manifest()).hasSize(3);
        assertThat(repository.reconcile().ok()).isTrue();
    }

    @Test
    void fullReindexWithADifferentEmbeddingModelWorksOnTheSampleSet() throws IOException {
        copySamples();
        service.ingestAll();
        List<Map<String, Object>> before = jdbc.queryForList(
                "SELECT id::text, content, (metadata::jsonb - 'embedding_model')::text AS meta FROM vector_store ORDER BY id");
        String query = jdbc.queryForObject("SELECT content FROM vector_store WHERE content LIKE '%Category 1 | 3 | Team A%'",
                String.class);
        assertThat(reindex.reindexReason()).isEmpty();

        fake().model = "fake-model-b";
        fake().dims = 384;
        assertThat(reindex.reindexReason()).hasValueSatisfying(r -> assertThat(r).contains("768").contains("384"));

        ReindexResult result = reindex.reindex();

        assertThat(result.documents()).isEqualTo(3);
        assertThat(result.chunks()).isEqualTo(before.size());
        assertThat(result.previousModels()).containsExactly(FakeEmbeddingModel.MODEL);
        assertThat(result.previousDimensions()).isEqualTo(768);
        assertThat(result.model()).isEqualTo("fake-model-b");
        assertThat(result.dimensions()).isEqualTo(384);
        assertThat(result.reconciliation().ok()).isTrue();
        assertThat(repository.vectorDimensions()).isEqualTo(384);
        // same chunks, same ids, same metadata apart from the model
        assertThat(jdbc.queryForList(
                "SELECT id::text, content, (metadata::jsonb - 'embedding_model')::text AS meta FROM vector_store ORDER BY id"))
                .isEqualTo(before);
        assertThat(jdbc.queryForList("SELECT DISTINCT metadata->>'embedding_model' FROM vector_store", String.class))
                .containsExactly("fake-model-b");
        assertThat(repository.manifest()).allSatisfy(e -> {
            assertThat(e.embeddingModel()).isEqualTo("fake-model-b");
            assertThat(e.embeddingDimensions()).isEqualTo(384);
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'spring_ai_vector_index' "
                + "AND indexdef LIKE '%hnsw%vector_cosine_ops%'", Integer.class)).isEqualTo(1);
        assertThat(reindex.reindexReason()).isEmpty();

        // queries and new ingests work with the new model
        List<Document> hits = search(query);
        assertThat(hits.get(0).getText()).isEqualTo(query);
        PdfTestFiles.longDocument(RESOURCES.resolve("new.pdf"), 1, "after reindex");
        assertThat(service.ingestByName("new.pdf").status()).isEqualTo(Status.INGESTED);
        assertThat(repository.reconcile().ok()).isTrue();
    }

    @Test
    void failedReindexLeavesTheOldIndexIntact() throws IOException {
        copySamples();
        service.ingestAll();
        List<Map<String, Object>> before = jdbc.queryForList(
                "SELECT id::text, content, metadata::text, embedding::text FROM vector_store ORDER BY id");
        List<ManifestEntry> manifest = repository.manifest();

        fake().model = "fake-model-b";
        fake().dims = 384;
        // fail once part of the new index has been written (inside the re-index transaction)
        fake().onCall = n -> {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM vector_store_reindex", Integer.class) > 0) {
                throw new IllegalStateException("Ollama went away during the re-index");
            }
        };
        assertThatThrownBy(() -> reindex.reindex()).hasMessageContaining("Ollama went away during the re-index");

        assertThat(repository.vectorDimensions()).isEqualTo(768);
        assertThat(jdbc.queryForList("SELECT id::text, content, metadata::text, embedding::text FROM vector_store ORDER BY id"))
                .isEqualTo(before);
        assertThat(repository.manifest()).isEqualTo(manifest);
        assertThat(jdbc.queryForObject("SELECT to_regclass('vector_store_reindex') IS NULL", Boolean.class)).isTrue();
    }

    // ---------------- helpers ----------------

    private static String docId(List<IngestResult> results, String source) {
        return results.stream().filter(r -> r.source().equals(source)).findFirst().orElseThrow().docId();
    }

    private List<Document> search(String query) {
        return vectorStore.similaritySearch(SearchRequest.builder().query(query).topK(5).build());
    }

    private FakeEmbeddingModel fake() {
        return (FakeEmbeddingModel) embeddingModel;
    }

    private int expectedChunks(String name) {
        Path file = RESOURCES.resolve(name);
        try {
            List<Chunk> chunks = chunker.chunk(DocumentIdentity.docId(RESOURCES, file), 1, name,
                    DocumentIdentity.checksum(file), extractor.extract(file));
            return chunks.size();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private int countAll() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM vector_store", Integer.class);
    }

    private int countRows(String docId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM vector_store WHERE metadata->>'doc_id' = ?",
                Integer.class, docId);
    }

    private Set<String> checksums(String docId) {
        return Set.copyOf(jdbc.queryForList("SELECT DISTINCT metadata->>'checksum' FROM vector_store "
                + "WHERE metadata->>'doc_id' = ?", String.class, docId));
    }

    private List<Map<String, Object>> snapshot() {
        return jdbc.queryForList("SELECT id::text, content, metadata::text FROM vector_store ORDER BY id");
    }

    private static void copySamples() throws IOException {
        Path samples = Stream.of(Path.of("..", "resources"), Path.of("resources"))
                .filter(p -> Files.isRegularFile(p.resolve("sample-tables.pdf")))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Cannot find the sample PDFs in ./resources"));
        for (String name : SAMPLES.split(",")) {
            Files.copy(samples.resolve(name), RESOURCES.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("ingest-it-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
