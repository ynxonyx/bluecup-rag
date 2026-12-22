package com.example.rag.api;

import com.example.rag.HttpUtil;
import com.example.rag.repo.ConversationRepository;
import com.example.rag.repo.VectorRepository.SearchResult;
import com.example.rag.service.RagService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class QueryHandler implements HttpHandler {
    private static final int HISTORY_LIMIT = 10;
    private static final int TITLE_LIMIT = 30;

    private final HttpUtil httpUtil;
    private final ObjectMapper mapper;
    private final RagService ragService;
    private final ConversationRepository conversationRepository;

    public QueryHandler(HttpUtil httpUtil, ObjectMapper mapper, RagService ragService,
                        ConversationRepository conversationRepository) {
        this.httpUtil = httpUtil;
        this.mapper = mapper;
        this.ragService = ragService;
        this.conversationRepository = conversationRepository;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            httpUtil.handleOptions(exchange);
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            httpUtil.sendError(exchange, 405, "method not allowed");
            return;
        }
        try {
            JsonNode body;
            try {
                body = mapper.readTree(httpUtil.readBody(exchange));
            } catch (Exception e) {
                httpUtil.sendError(exchange, 400, "invalid JSON body");
                return;
            }
            JsonNode questionNode = body.path("question");
            if (!questionNode.isTextual() || questionNode.asText().isBlank()) {
                httpUtil.sendError(exchange, 400, "question is required");
                return;
            }
            String question = questionNode.asText();

            Long conversationId = parseConversationId(body.path("conversationId"));
            if (conversationId != null && !conversationRepository.exists(conversationId)) {
                httpUtil.sendError(exchange, 404, "conversation not found");
                return;
            }

            List<RagService.ChatTurn> history = new ArrayList<>();
            if (conversationId != null) {
                for (ConversationRepository.Turn turn : conversationRepository.recentTurns(conversationId, HISTORY_LIMIT)) {
                    history.add(new RagService.ChatTurn(turn.role(), turn.content()));
                }
            }

            if (body.path("stream").asBoolean(false)) {
                handleStream(exchange, question, conversationId, history);
                return;
            }

            RagService.QueryResult result = ragService.query(question, history);
            List<Map<String, Object>> sources = toSources(result.sources());

            long savedConversationId = conversationId != null
                    ? conversationId
                    : conversationRepository.createConversation(buildTitle(question));
            conversationRepository.saveExchange(
                    savedConversationId, question, result.answer(), mapper.writeValueAsString(sources));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("conversationId", savedConversationId);
            response.put("question", result.question());
            response.put("answer", result.answer());
            response.put("sources", sources);
            httpUtil.sendJson(exchange, 200, response);
        } catch (IllegalArgumentException e) {
            httpUtil.sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            httpUtil.sendError(exchange, 500, e.getMessage());
        }
    }

    private void handleStream(HttpExchange exchange, String question, Long conversationId,
                              List<RagService.ChatTurn> history) throws Exception {
        boolean created = conversationId == null;
        long savedConversationId = created
                ? conversationRepository.createConversation(buildTitle(question))
                : conversationId;
        httpUtil.startSse(exchange);
        OutputStream out = exchange.getResponseBody();
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("type", "meta");
            meta.put("conversationId", savedConversationId);
            sendSse(out, meta);

            RagService.QueryResult result = ragService.queryStream(question, history, delta -> {
                Map<String, Object> event = new LinkedHashMap<>();
                event.put("type", "delta");
                event.put("content", delta);
                try {
                    sendSse(out, event);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            List<Map<String, Object>> sources = toSources(result.sources());
            conversationRepository.saveExchange(
                    savedConversationId, question, result.answer(), mapper.writeValueAsString(sources));

            Map<String, Object> done = new LinkedHashMap<>();
            done.put("type", "done");
            done.put("conversationId", savedConversationId);
            done.put("question", result.question());
            done.put("answer", result.answer());
            done.put("sources", sources);
            sendSse(out, done);
        } catch (Exception e) {
            e.printStackTrace();
            try {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("type", "error");
                error.put("error", e.getMessage() == null ? "query failed" : e.getMessage());
                sendSse(out, error);
            } catch (IOException ignored) {
                // client already disconnected
            }
            if (created) {
                try {
                    conversationRepository.deleteConversation(savedConversationId);
                } catch (Exception ignored) {
                    // best effort cleanup
                }
            }
        } finally {
            try {
                out.close();
            } catch (IOException ignored) {
                // ignore close failure
            }
            exchange.close();
        }
    }

    private void sendSse(OutputStream out, Object payload) throws IOException {
        String line = "data: " + mapper.writeValueAsString(payload) + "\n\n";
        out.write(line.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private List<Map<String, Object>> toSources(List<SearchResult> results) {
        List<Map<String, Object>> sources = new ArrayList<>();
        for (SearchResult s : results) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("source", s.source());
            item.put("chunkIndex", s.chunkIndex());
            item.put("content", s.content());
            item.put("similarity", s.similarity());
            sources.add(item);
        }
        return sources;
    }

    private Long parseConversationId(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.canConvertToLong()) {
            throw new IllegalArgumentException("invalid conversationId");
        }
        return node.asLong();
    }

    private String buildTitle(String question) {
        String normalized = question.trim().replaceAll("\\s+", " ");
        if (normalized.length() <= TITLE_LIMIT) {
            return normalized;
        }
        return normalized.substring(0, TITLE_LIMIT) + "…";
    }
}
