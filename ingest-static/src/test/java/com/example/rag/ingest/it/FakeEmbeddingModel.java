package com.example.rag.ingest.it;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Deterministic embedding model for tests, so no Ollama is needed. Each call can run a hook
 * (to look at the database in the middle of a write) or fail (to simulate Ollama going down).
 */
class FakeEmbeddingModel implements EmbeddingModel {

    static final int DIMENSIONS = 768;

    final AtomicInteger calls = new AtomicInteger();
    /** Fail on this call number (1-based); 0 means never fail. */
    volatile int failOnCall;
    /** Runs at the start of every call with the call number. */
    volatile IntConsumer onCall = n -> { };

    void reset() {
        calls.set(0);
        failOnCall = 0;
        onCall = n -> { };
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        int n = calls.incrementAndGet();
        onCall.accept(n);
        if (failOnCall > 0 && n == failOnCall) {
            throw new IllegalStateException("Simulated embedding failure on call " + n);
        }
        List<Embedding> embeddings = new ArrayList<>();
        List<String> texts = request.getInstructions();
        for (int i = 0; i < texts.size(); i++) {
            embeddings.add(new Embedding(vector(texts.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return vector(document.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    private static float[] vector(String text) {
        float[] v = new float[DIMENSIONS];
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < bytes.length; i++) {
            v[(i * 31 + bytes[i]) % DIMENSIONS] += 1f;
        }
        v[0] += 1f; // never the zero vector
        return v;
    }
}
