package com.example.rag.ingest.support;

import com.example.rag.ingest.model.Chunk;
import com.example.rag.ingest.store.ChunkRepository;
import com.example.rag.ingest.store.DocumentSummary;
import com.example.rag.ingest.store.DriftReport;
import com.example.rag.ingest.store.ManifestEntry;
import com.example.rag.ingest.store.OrphanReport;
import com.example.rag.ingest.store.StoredChunk;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Test double: same id overwrites, like the real vector store. */
public class InMemoryChunkRepository implements ChunkRepository {

    public final Map<String, Chunk> byId = new LinkedHashMap<>();
    public final Map<String, ManifestEntry> manifest = new LinkedHashMap<>();
    public boolean failOnSave;
    public boolean failOnReplace;
    public int saveCalls;

    @Override
    public boolean existsByDocIdAndChecksum(String docId, String checksum) {
        return byId.values().stream().anyMatch(c -> c.docId().equals(docId) && c.checksum().equals(checksum));
    }

    @Override
    public boolean existsByDocId(String docId) {
        return countByDocId(docId) > 0;
    }

    @Override
    public int latestVersionByDocId(String docId) {
        return byId.values().stream()
                .filter(c -> c.docId().equals(docId))
                .mapToInt(Chunk::version)
                .max()
                .orElse(0);
    }

    @Override
    public void saveAll(List<Chunk> chunks) {
        saveCalls++;
        // store half first, then fail, to prove the service cleans up partial writes
        for (int i = 0; i < chunks.size(); i++) {
            if (failOnSave && i == chunks.size() / 2) {
                throw new IllegalStateException("embedding service unavailable");
            }
            byId.put(chunks.get(i).id(), chunks.get(i));
        }
    }

    @Override
    public void replaceDocument(String docId, List<Chunk> chunks) {
        saveCalls++;
        Map<String, Chunk> replacement = new LinkedHashMap<>(byId);
        replacement.values().removeIf(c -> c.docId().equals(docId));
        for (int i = 0; i < chunks.size(); i++) {
            if (failOnReplace && i == chunks.size() / 2) {
                throw new IllegalStateException("embedding service unavailable");
            }
            replacement.put(chunks.get(i).id(), chunks.get(i));
        }
        byId.clear();
        byId.putAll(replacement);
        Chunk first = chunks.get(0);
        manifest.put(docId, new ManifestEntry(docId, first.source(), first.checksum(), first.version(),
                "test-embedding-model", 768, chunks.size(), OffsetDateTime.now(), OffsetDateTime.now()));
    }

    @Override
    public int deleteByDocId(String docId) {
        manifest.remove(docId);
        int before = byId.size();
        byId.values().removeIf(c -> c.docId().equals(docId));
        return before - byId.size();
    }

    @Override
    public long countByDocId(String docId) {
        return byId.values().stream().filter(c -> c.docId().equals(docId)).count();
    }

    @Override
    public List<StoredChunk> sample(int count) {
        return byId.entrySet().stream().limit(count)
                .map(e -> new StoredChunk(e.getKey(), e.getValue().text(), e.getValue().metadata("test").toString()))
                .toList();
    }

    @Override
    public int deleteDocument(String docId) {
        return deleteByDocId(docId);
    }

    @Override
    public Optional<String> sourceOf(String docId) {
        return byId.values().stream().filter(c -> c.docId().equals(docId)).map(Chunk::source).findFirst();
    }

    @Override
    public List<DocumentSummary> documents() {
        return byId.values().stream().collect(Collectors.groupingBy(Chunk::docId, LinkedHashMap::new, Collectors.toList()))
                .values().stream()
                .map(cs -> new DocumentSummary(cs.get(0).docId(), cs.get(0).source(), cs.get(0).version(),
                        cs.get(0).checksum(), cs.size()))
                .toList();
    }

    @Override
    public OrphanReport orphanCheck() {
        Map<String, Integer> latest = new LinkedHashMap<>();
        byId.values().forEach(c -> latest.merge(c.docId(), c.version(), Math::max));
        long stale = byId.values().stream().filter(c -> c.version() < latest.get(c.docId())).count();
        return new OrphanReport(byId.size(), 0, 0, stale, stale);
    }

    @Override
    public List<ManifestEntry> manifest() {
        return List.copyOf(manifest.values());
    }

    @Override
    public Optional<ManifestEntry> manifestEntry(String docId) {
        return Optional.ofNullable(manifest.get(docId));
    }

    @Override
    public boolean backfillManifest(String docId) {
        List<Chunk> chunks = byId.values().stream().filter(c -> c.docId().equals(docId)).toList();
        if (chunks.isEmpty() || manifest.containsKey(docId)) {
            return false;
        }
        Chunk first = chunks.get(0);
        manifest.put(docId, new ManifestEntry(docId, first.source(), first.checksum(), first.version(),
                "test-embedding-model", 768, chunks.size(), OffsetDateTime.now(), OffsetDateTime.now()));
        return true;
    }

    @Override
    public int vectorDimensions() {
        return 768;
    }

    @Override
    public DriftReport reconcile() {
        List<DriftReport.Drift> drift = new ArrayList<>();
        Map<String, List<Chunk>> stored = byId.values().stream()
                .collect(Collectors.groupingBy(Chunk::docId, LinkedHashMap::new, Collectors.toList()));
        for (ManifestEntry e : manifest.values()) {
            List<Chunk> cs = stored.get(e.docId());
            if (cs == null) {
                drift.add(new DriftReport.Drift(e.docId(), e.source(), "MISSING_IN_VECTOR_STORE", "", ""));
            } else if (cs.size() != e.chunkCount()) {
                drift.add(new DriftReport.Drift(e.docId(), e.source(), "CHUNK_COUNT",
                        String.valueOf(e.chunkCount()), String.valueOf(cs.size())));
            }
        }
        stored.keySet().stream().filter(id -> !manifest.containsKey(id)).forEach(id ->
                drift.add(new DriftReport.Drift(id, null, "MISSING_IN_MANIFEST", "", "")));
        return new DriftReport(manifest.size(), stored.size(), 768, drift);
    }
}
