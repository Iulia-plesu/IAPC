package com.example.rag.ingest.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads the model from {@code app.embedding-model} (which follows
 * {@code spring.ai.ollama.embedding.options.model}) and the size from
 * {@code spring.ai.vectorstore.pgvector.dimensions}. In Docker Compose both come from
 * {@code EMBEDDING_MODEL} and {@code EMBEDDING_DIMENSIONS} in {@code .env}.
 */
@Component
public class ConfiguredEmbeddingSettings implements EmbeddingSettings {

    private final String model;
    private final int dimensions;

    public ConfiguredEmbeddingSettings(IngestProperties properties,
                                       @Value("${spring.ai.vectorstore.pgvector.dimensions:768}") int dimensions) {
        this.model = properties.embeddingModel();
        this.dimensions = dimensions;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}
