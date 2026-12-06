package com.example.rag.ingest.it;

import com.example.rag.ingest.config.EmbeddingSettings;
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
class FakeEmbeddingModel implements EmbeddingModel, EmbeddingSettings {

    static final int DIMENSIONS = 768;
    static final String MODEL = "fake-model-a";

    /** The model can be switched, to test a re-index with another model and vector size. */
    volatile String model = MODEL;
    volatile int dims = DIMENSIONS;

    final AtomicInteger calls = new AtomicInteger();
    /** Fail on this call number (1-based); 0 means never fail. */
    volatile int failOnCall;
    /** Runs at the start of every call with the call number. */
    volatile IntConsumer onCall = n -> { };

    void reset() {
        model = MODEL;
        dims = DIMENSIONS;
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
        return dims;
    }

    @Override
    public String model() {
        return model;
    }

    /** Different models give different vectors: the model name is part of the hash. */
    private float[] vector(String text) {
        int size = dims;
        float[] v = new float[size];
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int salt = model.hashCode() & 0xff;
        for (int i = 0; i < bytes.length; i++) {
            v[Math.floorMod(i * 31 + bytes[i] + salt, size)] += 1f;
        }
        v[0] += 1f; // never the zero vector
        return v;
    }
}
