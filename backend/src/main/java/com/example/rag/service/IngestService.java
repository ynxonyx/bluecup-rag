package com.example.rag.service;

import com.example.rag.repo.VectorRepository;
import com.example.rag.util.TextSplitter;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

public class IngestService {
    private final EmbeddingClient embeddingClient;
    private final VectorRepository vectorRepository;
    private final int chunkSize;
    private final int chunkOverlap;

    public IngestService(EmbeddingClient embeddingClient, VectorRepository vectorRepository,
                         int chunkSize, int chunkOverlap) {
        this.embeddingClient = embeddingClient;
        this.vectorRepository = vectorRepository;
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public int ingest(String filename, String content) throws IOException, SQLException {
        List<String> chunks = TextSplitter.split(content, chunkSize, chunkOverlap);
        for (int i = 0; i < chunks.size(); i++) {
            float[] embedding = embeddingClient.embed(chunks.get(i));
            vectorRepository.insert(filename, i, chunks.get(i), embedding);
        }
        return chunks.size();
    }
}
