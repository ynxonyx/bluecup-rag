package com.example.rag.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class EmbeddingClient {
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final OkHttpClient httpClient;
    private final ObjectMapper mapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int dimensions;

    public EmbeddingClient(ObjectMapper mapper, String baseUrl, String apiKey, String model, int dimensions) {
        this.mapper = mapper;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.dimensions = dimensions;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build();
    }

    public float[] embed(String text) throws IOException {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.put("input", text);
        Request request = new Request.Builder()
                .url(baseUrl + "/embeddings")
                .header("Authorization", "Bearer " + apiKey)
                .post(RequestBody.create(mapper.writeValueAsString(body), JSON))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            String responseBody = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                throw new IOException("Embedding API error " + response.code() + ": " + responseBody);
            }
            JsonNode embeddingNode = mapper.readTree(responseBody).path("data").path(0).path("embedding");
            if (!embeddingNode.isArray()) {
                throw new IOException("Embedding API response missing data[0].embedding: " + responseBody);
            }
            float[] vector = new float[embeddingNode.size()];
            for (int i = 0; i < vector.length; i++) {
                vector[i] = (float) embeddingNode.get(i).asDouble();
            }
            if (vector.length != dimensions) {
                throw new IllegalStateException(
                        "Embedding dimension mismatch: expected " + dimensions + ", got " + vector.length);
            }
            return vector;
        }
    }
}
