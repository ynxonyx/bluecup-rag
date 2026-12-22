package com.example.rag;

import com.example.rag.api.ConversationHandler;
import com.example.rag.api.DocumentHandler;
import com.example.rag.api.QueryHandler;
import com.example.rag.repo.ConversationRepository;
import com.example.rag.repo.DocumentRepository;
import com.example.rag.repo.VectorRepository;
import com.example.rag.service.ChatClient;
import com.example.rag.service.EmbeddingClient;
import com.example.rag.service.IngestService;
import com.example.rag.service.RagService;
import com.example.rag.service.RetrievalService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

public class Main {
    public static void main(String[] args) throws Exception {
        Config config = Config.load();
        ObjectMapper mapper = new ObjectMapper();

        VectorRepository repository = new VectorRepository(
                config.pgUrl(), config.pgUser(), config.pgPassword(), config.embeddingDimensions());
        repository.initSchema();
        DocumentRepository documentRepository = new DocumentRepository(
                config.pgUrl(), config.pgUser(), config.pgPassword());
        documentRepository.initSchema();
        ConversationRepository conversationRepository = new ConversationRepository(
                config.pgUrl(), config.pgUser(), config.pgPassword(), mapper);
        conversationRepository.initSchema();

        EmbeddingClient embeddingClient = new EmbeddingClient(
                mapper, config.embeddingBaseUrl(), config.embeddingApiKey(),
                config.embeddingModel(), config.embeddingDimensions(), config.embeddingApiStyle());
        ChatClient chatClient = new ChatClient(
                mapper, config.openaiBaseUrl(), config.openaiApiKey(), config.chatModel());

        IngestService ingestService = new IngestService(
                embeddingClient, repository, documentRepository, config.chunkSize(), config.chunkOverlap());
        RetrievalService retrievalService = new RetrievalService(
                embeddingClient, repository, config.topK(), config.similarityThreshold());
        RagService ragService = new RagService(retrievalService, chatClient);
        HttpUtil httpUtil = new HttpUtil(mapper);

        HttpServer server = HttpServer.create(new InetSocketAddress(config.serverPort()), 0);
        server.createContext("/api/v1/documents",
                new DocumentHandler(httpUtil, mapper, ingestService, documentRepository));
        server.createContext("/api/v1/conversations",
                new ConversationHandler(httpUtil, conversationRepository));
        server.createContext("/api/v1/query",
                new QueryHandler(httpUtil, mapper, ragService, conversationRepository));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("RAG backend listening on http://localhost:" + config.serverPort());
    }
}
