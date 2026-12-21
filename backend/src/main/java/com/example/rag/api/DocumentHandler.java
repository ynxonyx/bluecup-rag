package com.example.rag.api;

import com.example.rag.HttpUtil;
import com.example.rag.service.IngestService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public class DocumentHandler implements HttpHandler {
    private final HttpUtil httpUtil;
    private final ObjectMapper mapper;
    private final IngestService ingestService;

    public DocumentHandler(HttpUtil httpUtil, ObjectMapper mapper, IngestService ingestService) {
        this.httpUtil = httpUtil;
        this.mapper = mapper;
        this.ingestService = ingestService;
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
            JsonNode filenameNode = body.path("filename");
            JsonNode contentNode = body.path("content");
            if (!filenameNode.isTextual() || filenameNode.asText().isBlank()) {
                httpUtil.sendError(exchange, 400, "filename is required");
                return;
            }
            if (!contentNode.isTextual() || contentNode.asText().isBlank()) {
                httpUtil.sendError(exchange, 400, "content is required");
                return;
            }
            String filename = filenameNode.asText();
            int chunksCount = ingestService.ingest(filename, contentNode.asText());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("filename", filename);
            result.put("chunksCount", chunksCount);
            result.put("status", "ok");
            httpUtil.sendJson(exchange, 200, result);
        } catch (IllegalArgumentException e) {
            httpUtil.sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            httpUtil.sendError(exchange, 500, e.getMessage());
        }
    }
}
