package com.example.rag.api;

import com.example.rag.HttpUtil;
import com.example.rag.repo.VectorRepository.SearchResult;
import com.example.rag.service.RagService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class QueryHandler implements HttpHandler {
    private final HttpUtil httpUtil;
    private final ObjectMapper mapper;
    private final RagService ragService;

    public QueryHandler(HttpUtil httpUtil, ObjectMapper mapper, RagService ragService) {
        this.httpUtil = httpUtil;
        this.mapper = mapper;
        this.ragService = ragService;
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
            RagService.QueryResult result = ragService.query(question);

            List<Map<String, Object>> sources = new ArrayList<>();
            for (SearchResult s : result.sources()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("source", s.source());
                item.put("chunkIndex", s.chunkIndex());
                item.put("content", s.content());
                item.put("similarity", s.similarity());
                sources.add(item);
            }
            Map<String, Object> response = new LinkedHashMap<>();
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
}
