package com.example.rag.ingest.config;

/** The embedding model the service uses now, and the size of its vectors. */
public interface EmbeddingSettings {

    /** Model name, recorded in every chunk and in the manifest (e.g. nomic-embed-text). */
    String model();

    /** Vector size of the model (e.g. 768); the vector_store column must have this size. */
    int dimensions();
}
