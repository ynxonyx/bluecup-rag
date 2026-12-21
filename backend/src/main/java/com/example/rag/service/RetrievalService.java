package com.example.rag.service;

import com.example.rag.repo.VectorRepository;
import com.example.rag.repo.VectorRepository.SearchResult;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

public class RetrievalService {
    private final EmbeddingClient embeddingClient;
    private final VectorRepository vectorRepository;
    private final int topK;
    private final double threshold;

    public RetrievalService(EmbeddingClient embeddingClient, VectorRepository vectorRepository,
                            int topK, double threshold) {
        this.embeddingClient = embeddingClient;
        this.vectorRepository = vectorRepository;
        this.topK = topK;
        this.threshold = threshold;
    }

    public List<SearchResult> retrieve(String question) throws IOException, SQLException {
        float[] queryVector = embeddingClient.embed(question);
        return vectorRepository.search(queryVector, topK, threshold);
    }
}
