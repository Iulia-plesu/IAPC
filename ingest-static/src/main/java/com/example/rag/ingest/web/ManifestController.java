package com.example.rag.ingest.web;

import com.example.rag.ingest.config.EmbeddingSettings;
import com.example.rag.ingest.service.ReindexResult;
import com.example.rag.ingest.service.ReindexService;
import com.example.rag.ingest.store.ChunkRepository;
import com.example.rag.ingest.store.DriftReport;
import com.example.rag.ingest.store.ManifestEntry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Task 4 endpoints (through the gateway, prefix /ingest-static):
 * <ul>
 *   <li>GET  /ingest/manifest: the manifest (doc_id, checksum, version, timestamps, embedding model, chunk count)</li>
 *   <li>GET  /ingest/manifest/reconcile: drift between the manifest and the vector store</li>
 *   <li>GET  /ingest/reindex: configured model and whether a re-index is needed</li>
 *   <li>POST /ingest/reindex: full re-index with the configured embedding model</li>
 * </ul>
 */
@RestController
@RequestMapping("/ingest")
public class ManifestController {

    private final ChunkRepository repository;
    private final ReindexService reindex;
    private final EmbeddingSettings settings;

    public ManifestController(ChunkRepository repository, ReindexService reindex, EmbeddingSettings settings) {
        this.repository = repository;
        this.reindex = reindex;
        this.settings = settings;
    }

    @GetMapping("/manifest")
    public List<ManifestEntry> manifest() {
        return repository.manifest();
    }

    @GetMapping("/manifest/reconcile")
    public DriftReport reconcile() {
        return repository.reconcile();
    }

    @GetMapping("/reindex")
    public Map<String, Object> reindexStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("configuredModel", settings.model());
        status.put("configuredDimensions", settings.dimensions());
        status.put("storedDimensions", repository.vectorDimensions());
        String reason = reindex.reindexReason().orElse(null);
        status.put("reindexNeeded", reason != null);
        status.put("reason", reason);
        return status;
    }

    @PostMapping("/reindex")
    public ReindexResult reindex() {
        return reindex.reindex();
    }
}
