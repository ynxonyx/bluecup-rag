package com.example.rag.service;

import com.example.rag.repo.DocumentRepository;
import com.example.rag.repo.VectorRepository;
import com.example.rag.util.TextSplitter;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class IngestService {
    private final EmbeddingClient embeddingClient;
    private final VectorRepository vectorRepository;
    private final DocumentRepository documentRepository;
    private final int chunkSize;
    private final int chunkOverlap;

    public IngestService(EmbeddingClient embeddingClient, VectorRepository vectorRepository,
                         DocumentRepository documentRepository, int chunkSize, int chunkOverlap) {
        this.embeddingClient = embeddingClient;
        this.vectorRepository = vectorRepository;
        this.documentRepository = documentRepository;
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public int ingest(String filename, String content) throws IOException, SQLException {
        List<String> chunks = TextSplitter.split(content, chunkSize, chunkOverlap);
        List<float[]> embeddings = embedChunks(chunks);
        vectorRepository.replaceSource(filename, chunks, embeddings);
        documentRepository.upsert(filename, content, chunks.size());
        return chunks.size();
    }

    public int update(long id, String newFilename, String content) throws IOException, SQLException {
        DocumentRepository.DocumentDetail existing = documentRepository.findById(id);
        if (existing == null) {
            throw new IllegalArgumentException("document not found");
        }
        String filename = newFilename == null || newFilename.isBlank() ? existing.filename() : newFilename.trim();
        if (!filename.equals(existing.filename()) && documentRepository.existsByFilename(filename)) {
            throw new IllegalArgumentException("filename already exists");
        }
        List<String> chunks = TextSplitter.split(content, chunkSize, chunkOverlap);
        List<float[]> embeddings = embedChunks(chunks);
        vectorRepository.replaceSource(filename, chunks, embeddings);
        documentRepository.updateDocument(id, existing.filename(), filename, content, chunks.size());
        return chunks.size();
    }

    private List<float[]> embedChunks(List<String> chunks) throws IOException {
        List<float[]> embeddings = new ArrayList<>(chunks.size());
        for (String chunk : chunks) {
            embeddings.add(embeddingClient.embed(chunk));
        }
        return embeddings;
    }
}
