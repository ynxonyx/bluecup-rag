package com.example.rag.service;

import com.example.rag.repo.VectorRepository.SearchResult;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

public class RagService {
    public record ChatTurn(String role, String content) {}
    public record QueryResult(String question, String answer, List<SearchResult> sources) {}

    private final RetrievalService retrievalService;
    private final ChatClient chatClient;

    public RagService(RetrievalService retrievalService, ChatClient chatClient) {
        this.retrievalService = retrievalService;
        this.chatClient = chatClient;
    }

    public QueryResult query(String question, List<ChatTurn> history) throws IOException, SQLException {
        return queryStream(question, history, delta -> {});
    }

    public QueryResult queryStream(String question, List<ChatTurn> history, Consumer<String> onDelta)
            throws IOException, SQLException {
        List<SearchResult> sources = retrievalService.retrieve(question);
        String prompt = sources.isEmpty()
                ? buildGeneralPrompt(question, history)
                : buildRagPrompt(question, sources, history);
        String answer = chatClient.chatStream(prompt, onDelta);
        return new QueryResult(question, answer, sources);
    }

    private String buildGeneralPrompt(String question, List<ChatTurn> history) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个友好、乐于助人的中文对话助手。\n");
        sb.append("当前问题没有命中知识库资料，请直接依据你自身的知识回答用户；不确定时请如实说明。\n\n");
        appendHistory(sb, history);
        sb.append("问题：").append(question);
        return sb.toString();
    }

    private String buildRagPrompt(String question, List<SearchResult> sources, List<ChatTurn> history) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个知识库问答助手。\n");
        sb.append("请优先依据下面提供的资料回答问题。如果资料与问题无关或资料中没有相关信息，可以结合你自身的通用知识回答，并说明该部分并非来自知识库资料。\n");
        sb.append("回答时可以参考对话历史理解问题的指代和上下文。\n\n");
        appendHistory(sb, history);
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

    private void appendHistory(StringBuilder sb, List<ChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return;
        }
        sb.append("对话历史：\n");
        for (ChatTurn turn : history) {
            String label = "user".equals(turn.role()) ? "用户" : "助手";
            sb.append(label).append("：").append(turn.content()).append("\n");
        }
        sb.append("\n");
    }
}
