package com.example.rag.service;

import com.example.rag.repo.VectorRepository.SearchResult;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

public class RagService {
    public record QueryResult(String question, String answer, List<SearchResult> sources) {}

    private final RetrievalService retrievalService;
    private final ChatClient chatClient;

    public RagService(RetrievalService retrievalService, ChatClient chatClient) {
        this.retrievalService = retrievalService;
        this.chatClient = chatClient;
    }

    public QueryResult query(String question) throws IOException, SQLException {
        List<SearchResult> sources = retrievalService.retrieve(question);
        if (sources.isEmpty()) {
            return new QueryResult(question, "根据现有资料无法回答", List.of());
        }
        String answer = chatClient.chat(buildPrompt(question, sources));
        return new QueryResult(question, answer, sources);
    }

    private String buildPrompt(String question, List<SearchResult> sources) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个基于给定资料回答问题的助手。只使用下面提供的资料回答问题。\n");
        sb.append("如果资料中没有相关信息，直接回答“根据现有资料无法回答”，不要编造。\n\n");
        sb.append("资料：\n");
        for (int i = 0; i < sources.size(); i++) {
            SearchResult s = sources.get(i);
            sb.append("[").append(i + 1).append("] source=").append(s.source())
                    .append(", chunkIndex=").append(s.chunkIndex()).append("\n")
                    .append(s.content()).append("\n\n");
        }
        sb.append("问题：").append(question);
        return sb.toString();
    }
}
