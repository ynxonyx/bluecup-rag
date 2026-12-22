package com.example.rag.api;

import com.example.rag.HttpUtil;
import com.example.rag.repo.DocumentRepository;
import com.example.rag.service.IngestService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public class DocumentHandler implements HttpHandler {
    private static final String PREFIX = "/api/v1/documents";

    private final HttpUtil httpUtil;
    private final ObjectMapper mapper;
    private final IngestService ingestService;
    private final DocumentRepository documentRepository;

    public DocumentHandler(HttpUtil httpUtil, ObjectMapper mapper, IngestService ingestService,
                           DocumentRepository documentRepository) {
        this.httpUtil = httpUtil;
        this.mapper = mapper;
        this.ingestService = ingestService;
        this.documentRepository = documentRepository;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            httpUtil.handleOptions(exchange);
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String rest = path.startsWith(PREFIX) ? path.substring(PREFIX.length()) : "";
        if (rest.startsWith("/")) {
            rest = rest.substring(1);
        }
        if (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        try {
            if (rest.isEmpty()) {
                if ("GET".equalsIgnoreCase(method)) {
                    handleList(exchange);
                } else if ("POST".equalsIgnoreCase(method)) {
                    handleUpload(exchange);
                } else {
                    httpUtil.sendError(exchange, 405, "method not allowed");
                }
                return;
            }
            if (rest.contains("/")) {
                httpUtil.sendError(exchange, 404, "not found");
                return;
            }
            long id = parseId(rest);
            if ("GET".equalsIgnoreCase(method)) {
                handleDetail(exchange, id);
            } else if ("PUT".equalsIgnoreCase(method)) {
                handleUpdate(exchange, id);
            } else if ("DELETE".equalsIgnoreCase(method)) {
                handleDelete(exchange, id);
            } else {
                httpUtil.sendError(exchange, 405, "method not allowed");
            }
        } catch (IllegalArgumentException e) {
            httpUtil.sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            httpUtil.sendError(exchange, 500, e.getMessage());
        }
    }

    private void handleList(HttpExchange exchange) throws Exception {
        try {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("documents", documentRepository.list());
            httpUtil.sendJson(exchange, 200, result);
        } catch (Exception e) {
            e.printStackTrace();
            httpUtil.sendError(exchange, 500, e.getMessage());
        }
    }

    private void handleUpload(HttpExchange exchange) throws Exception {
        JsonNode body = readJsonBody(exchange);
        if (body == null) {
            return;
        }
        String filename = requireText(body, "filename");
        String content = requireText(body, "content");
        int chunksCount = ingestService.ingest(filename, content);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("filename", filename);
        result.put("chunksCount", chunksCount);
        result.put("status", "ok");
        httpUtil.sendJson(exchange, 200, result);
    }

    private void handleDetail(HttpExchange exchange, long id) throws Exception {
        DocumentRepository.DocumentDetail detail = documentRepository.findById(id);
        if (detail == null) {
            httpUtil.sendError(exchange, 404, "document not found");
            return;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", detail.id());
        result.put("filename", detail.filename());
        result.put("content", detail.content());
        result.put("chunksCount", detail.chunksCount());
        result.put("createdAt", detail.createdAt());
        httpUtil.sendJson(exchange, 200, result);
    }

    private void handleUpdate(HttpExchange exchange, long id) throws Exception {
        if (documentRepository.findById(id) == null) {
            httpUtil.sendError(exchange, 404, "document not found");
            return;
        }
        JsonNode body = readJsonBody(exchange);
        if (body == null) {
            return;
        }
        String filename = requireText(body, "filename");
        String content = requireText(body, "content");
        int chunksCount = ingestService.update(id, filename, content);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("filename", filename);
        result.put("chunksCount", chunksCount);
        result.put("status", "ok");
        httpUtil.sendJson(exchange, 200, result);
    }

    private void handleDelete(HttpExchange exchange, long id) throws Exception {
        if (!documentRepository.deleteDocument(id)) {
            httpUtil.sendError(exchange, 404, "document not found");
            return;
        }
        httpUtil.sendJson(exchange, 200, Map.of("status", "ok"));
    }

    private JsonNode readJsonBody(HttpExchange exchange) throws IOException {
        try {
            return mapper.readTree(httpUtil.readBody(exchange));
        } catch (Exception e) {
            httpUtil.sendError(exchange, 400, "invalid JSON body");
            return null;
        }
    }

    private String requireText(JsonNode body, String field) {
        JsonNode node = body.path(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return node.asText();
    }

    private long parseId(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid document id");
        }
    }
}
