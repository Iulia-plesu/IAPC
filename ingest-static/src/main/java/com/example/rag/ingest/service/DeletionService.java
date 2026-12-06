package com.example.rag.ingest.service;

import com.example.rag.ingest.IngestException;
import com.example.rag.ingest.config.IngestProperties;
import com.example.rag.ingest.model.DocumentIdentity;
import com.example.rag.ingest.service.DeleteResult.Status;
import com.example.rag.ingest.store.ChunkRepository;
import com.example.rag.ingest.store.OrphanReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Task 3: removes every chunk of a document, then checks that no orphaned vectors are left. */
@Service
public class DeletionService {

    private static final Logger log = LoggerFactory.getLogger(DeletionService.class);

    private final ChunkRepository repository;
    private final Path root;

    public DeletionService(ChunkRepository repository, IngestProperties properties) {
        this.repository = repository;
        this.root = Path.of(properties.resources().path()).toAbsolutePath().normalize();
    }

    /**
     * Deletes all chunks of {@code docId}. A doc_id that does not exist is not an error: nothing
     * changes and the result says {@link Status#NOT_FOUND} with a clear message.
     */
    public DeleteResult deleteByDocId(String docId) {
        if (docId == null || docId.isBlank()) {
            throw new IngestException("doc_id must not be empty");
        }
        String id = docId.strip();
        Optional<String> source = repository.sourceOf(id);
        if (source.isEmpty()) {
            log.info("Delete of {}: no such document, nothing deleted", id);
            OrphanReport report = repository.orphanCheck();
            return new DeleteResult(id, null, Status.NOT_FOUND, 0, 0, report,
                    "No document with doc_id " + id + " exists; nothing was deleted");
        }

        int deleted = repository.deleteDocument(id);
        long remaining = repository.countByDocId(id);
        OrphanReport report = repository.orphanCheck();
        if (remaining > 0) {
            // Cannot happen with one transaction, but never report success if it did.
            log.error("Delete of {} left {} chunks behind", id, remaining);
            throw new IllegalStateException("Delete of " + id + " left " + remaining + " chunks behind");
        }

        StringBuilder message = new StringBuilder("Deleted " + deleted + " chunks of " + source.get() + "; ");
        message.append(report.clean()
                ? "orphan check: 0 leftover vectors."
                : "orphan check: " + report.orphanVectors() + " orphaned vectors from other documents (see GET /ingest/orphans).");
        if (Files.isRegularFile(root.resolve(source.get()).normalize())) {
            message.append(" The file is still in the resources folder, so the next scan will ingest it again;"
                    + " remove the file to delete the document for good.");
        }
        log.info("Deleted {} (doc_id={}, {} chunks, {} orphaned vectors in the table)",
                source.get(), id, deleted, report.orphanVectors());
        return new DeleteResult(id, source.get(), Status.DELETED, deleted, remaining, report, message.toString());
    }

    /** Deletes a document given by its file name inside the resources folder (the file itself is not touched). */
    public DeleteResult deleteByName(String name) {
        if (name == null || name.isBlank()) {
            throw new IngestException("File name must not be empty");
        }
        Path path = root.resolve(name).toAbsolutePath().normalize();
        if (!path.startsWith(root)) {
            throw new IngestException("File must be inside the resources folder");
        }
        return deleteByDocId(DocumentIdentity.docId(root, path));
    }

    public OrphanReport orphanCheck() {
        return repository.orphanCheck();
    }
}
