package com.example.rag.api;

import com.example.rag.HttpUtil;
import com.example.rag.repo.ConversationRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public class ConversationHandler implements HttpHandler {
    private static final String PREFIX = "/api/v1/conversations";

    private final HttpUtil httpUtil;
    private final ConversationRepository conversationRepository;

    public ConversationHandler(HttpUtil httpUtil, ConversationRepository conversationRepository) {
        this.httpUtil = httpUtil;
        this.conversationRepository = conversationRepository;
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
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("conversations", conversationRepository.listConversations());
                    httpUtil.sendJson(exchange, 200, result);
                } else {
                    httpUtil.sendError(exchange, 405, "method not allowed");
                }
                return;
            }
            if (rest.endsWith("/messages")) {
                if (!"GET".equalsIgnoreCase(method)) {
                    httpUtil.sendError(exchange, 405, "method not allowed");
                    return;
                }
                long id = parseId(rest.substring(0, rest.length() - "/messages".length()));
                if (!conversationRepository.exists(id)) {
                    httpUtil.sendError(exchange, 404, "conversation not found");
                    return;
                }
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("conversationId", id);
                result.put("messages", conversationRepository.listMessages(id));
                httpUtil.sendJson(exchange, 200, result);
                return;
            }
            if (rest.contains("/")) {
                httpUtil.sendError(exchange, 404, "not found");
                return;
            }
            if ("DELETE".equalsIgnoreCase(method)) {
                long id = parseId(rest);
                if (!conversationRepository.deleteConversation(id)) {
                    httpUtil.sendError(exchange, 404, "conversation not found");
                    return;
                }
                httpUtil.sendJson(exchange, 200, Map.of("status", "ok"));
                return;
            }
            httpUtil.sendError(exchange, 405, "method not allowed");
        } catch (IllegalArgumentException e) {
            httpUtil.sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            httpUtil.sendError(exchange, 500, e.getMessage());
        }
    }

    private long parseId(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid conversation id");
        }
    }
}
