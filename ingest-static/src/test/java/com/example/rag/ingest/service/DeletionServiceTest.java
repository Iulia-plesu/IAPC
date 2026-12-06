package com.example.rag.ingest.service;

import com.example.rag.ingest.IngestException;
import com.example.rag.ingest.config.IngestProperties;
import com.example.rag.ingest.model.Chunk;
import com.example.rag.ingest.pdf.PdfPageExtractor;
import com.example.rag.ingest.service.DeleteResult.Status;
import com.example.rag.ingest.support.InMemoryChunkRepository;
import com.example.rag.ingest.support.PdfTestFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeletionServiceTest {

    @TempDir
    Path resources;

    InMemoryChunkRepository repository = new InMemoryChunkRepository();
    IngestionService ingestion;
    DeletionService deletion;

    @BeforeEach
    void setUp() {
        IngestProperties props = new IngestProperties(
                new IngestProperties.Resources(resources.toString()),
                new IngestProperties.Chunk(200, 20),
                "test-embedding-model",
                new IngestProperties.Ingest(false, false));
        ingestion = new IngestionService(repository, new PdfPageExtractor(), props);
        deletion = new DeletionService(repository, props);
    }

    private IngestResult ingest(String name, String topic) throws IOException {
        PdfTestFiles.longDocument(resources.resolve(name), 2, topic);
        return ingestion.ingestByName(name);
    }

    @Test
    void deletingByDocIdRemovesAllItsChunksAndNothingElse() throws IOException {
        IngestResult policy = ingest("policy.pdf", "retention");
        IngestResult other = ingest("other.pdf", "access");

        DeleteResult result = deletion.deleteByDocId(policy.docId());

        assertThat(result.status()).isEqualTo(Status.DELETED);
        assertThat(result.source()).isEqualTo("policy.pdf");
        assertThat(result.deletedChunks()).isEqualTo(policy.chunks());
        assertThat(result.remainingChunks()).isZero();
        assertThat(result.orphanCheck().orphanVectors()).isZero();
        assertThat(result.message()).contains("orphan check: 0 leftover vectors");
        assertThat(repository.countByDocId(policy.docId())).isZero();
        assertThat(repository.byId.values()).extracting(Chunk::docId).containsOnly(other.docId());
        assertThat(repository.byId).hasSize(other.chunks());
    }

    @Test
    void deletingANonExistentDocumentIsSafeAndSaysSo() throws IOException {
        ingest("policy.pdf", "retention");
        Map<String, Chunk> before = new LinkedHashMap<>(repository.byId);

        DeleteResult result = deletion.deleteByDocId("doc-0000000000000000");

        assertThat(result.status()).isEqualTo(Status.NOT_FOUND);
        assertThat(result.deletedChunks()).isZero();
        assertThat(result.message()).isEqualTo("No document with doc_id doc-0000000000000000 exists; nothing was deleted");
        assertThat(repository.byId).isEqualTo(before);
    }

    @Test
    void deletingTwiceIsSafe() throws IOException {
        IngestResult policy = ingest("policy.pdf", "retention");

        assertThat(deletion.deleteByDocId(policy.docId()).status()).isEqualTo(Status.DELETED);
        assertThat(deletion.deleteByDocId(policy.docId()).status()).isEqualTo(Status.NOT_FOUND);
    }

    @Test
    void deletingByFileNameUsesTheSameDocId() throws IOException {
        IngestResult policy = ingest("policy.pdf", "retention");

        DeleteResult result = deletion.deleteByName("policy.pdf");

        assertThat(result.docId()).isEqualTo(policy.docId());
        assertThat(result.status()).isEqualTo(Status.DELETED);
        assertThat(deletion.deleteByName("never-ingested.pdf").status()).isEqualTo(Status.NOT_FOUND);
    }

    @Test
    void warnsWhenTheFileIsStillInTheResourcesFolderAndCanBeIngestedAgain() throws IOException {
        IngestResult policy = ingest("policy.pdf", "retention");

        DeleteResult result = deletion.deleteByDocId(policy.docId());

        assertThat(result.message()).contains("still in the resources folder");
        IngestResult again = ingestion.ingestByName("policy.pdf");
        assertThat(again.status()).isEqualTo(IngestResult.Status.INGESTED);
        assertThat(repository.byId).hasSize(policy.chunks());

        Files.delete(resources.resolve("policy.pdf"));
        assertThat(deletion.deleteByDocId(policy.docId()).message()).doesNotContain("still in the resources folder");
    }

    @Test
    void deletingAnUpdatedDocumentRemovesEveryVersion() throws IOException {
        IngestResult first = ingest("policy.pdf", "retention");
        PdfTestFiles.longDocument(resources.resolve("policy.pdf"), 3, "archive");
        ingestion.ingestByName("policy.pdf");

        DeleteResult result = deletion.deleteByDocId(first.docId());

        assertThat(result.status()).isEqualTo(Status.DELETED);
        assertThat(repository.byId).isEmpty();
    }

    @Test
    void invalidInputIsRejectedWithAClearMessage() {
        assertThatThrownBy(() -> deletion.deleteByDocId(" ")).isInstanceOf(IngestException.class)
                .hasMessageContaining("doc_id must not be empty");
        assertThatThrownBy(() -> deletion.deleteByName("../outside.pdf")).isInstanceOf(IngestException.class)
                .hasMessageContaining("inside the resources folder");
    }
}
