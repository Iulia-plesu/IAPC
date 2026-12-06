package com.example.rag.ingest.web;

import com.example.rag.ingest.IngestException;
import com.example.rag.ingest.service.DeleteResult;
import com.example.rag.ingest.service.DeletionService;
import com.example.rag.ingest.store.ChunkRepository;
import com.example.rag.ingest.store.DocumentSummary;
import com.example.rag.ingest.store.OrphanReport;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Task 3 endpoints (through the gateway, prefix /ingest-static):
 * <ul>
 *   <li>GET    /ingest/documents: stored documents with their doc_id</li>
 *   <li>DELETE /ingest/documents/{docId}: delete all chunks of a document (404 with a message if unknown)</li>
 *   <li>DELETE /ingest/documents?name=file.pdf: same, by file name</li>
 *   <li>GET    /ingest/orphans: orphan check over the whole table</li>
 *   <li>GET    /ingest/search?q=...&amp;k=5: similarity search, to confirm deleted content is gone</li>
 * </ul>
 */
@RestController
@RequestMapping("/ingest")
public class DocumentController {

    private final DeletionService deletion;
    private final ChunkRepository repository;
    private final VectorStore vectorStore;

    public DocumentController(DeletionService deletion, ChunkRepository repository, VectorStore vectorStore) {
        this.deletion = deletion;
        this.repository = repository;
        this.vectorStore = vectorStore;
    }

    @GetMapping("/documents")
    public List<DocumentSummary> documents() {
        return repository.documents();
    }

    @DeleteMapping("/documents/{docId}")
    public ResponseEntity<DeleteResult> deleteById(@PathVariable String docId) {
        return respond(deletion.deleteByDocId(docId));
    }

    @DeleteMapping("/documents")
    public ResponseEntity<DeleteResult> deleteByName(@RequestParam String name) {
        return respond(deletion.deleteByName(name));
    }

    @GetMapping("/orphans")
    public OrphanReport orphans() {
        return deletion.orphanCheck();
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(@RequestParam String q, @RequestParam(defaultValue = "5") int k) {
        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder()
                .query(q).topK(Math.max(1, Math.min(k, 20))).build());
        return hits.stream().map(d -> {
            Map<String, Object> hit = new LinkedHashMap<>();
            hit.put("id", d.getId());
            hit.put("score", d.getScore());
            hit.put("metadata", d.getMetadata());
            hit.put("content", d.getText());
            return hit;
        }).toList();
    }

    private ResponseEntity<DeleteResult> respond(DeleteResult result) {
        HttpStatus status = result.status() == DeleteResult.Status.DELETED ? HttpStatus.OK : HttpStatus.NOT_FOUND;
        return ResponseEntity.status(status).body(result);
    }

    @ExceptionHandler(IngestException.class)
    public ResponseEntity<Map<String, String>> handle(IngestException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
