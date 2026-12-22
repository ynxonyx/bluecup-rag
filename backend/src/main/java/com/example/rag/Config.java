package com.example.rag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class Config {
    private final Properties props;

    private Config(Properties props) {
        this.props = props;
    }

    public static Config load() throws IOException {
        Path path = Path.of("config.properties");
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        }
        return new Config(props);
    }

    private String get(String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing config key: " + key);
        }
        return value.trim();
    }

    private String getOrDefault(String key, String fallback) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    public int serverPort() { return Integer.parseInt(get("server.port")); }
    public String pgUrl() { return get("pg.url"); }
    public String pgUser() { return get("pg.user"); }
    public String pgPassword() { return get("pg.password"); }
    public String openaiBaseUrl() { return get("openai.baseUrl"); }
    public String openaiApiKey() { return get("openai.apiKey"); }
    public String embeddingBaseUrl() { return getOrDefault("embedding.baseUrl", openaiBaseUrl()); }
    public String embeddingApiKey() { return getOrDefault("embedding.apiKey", openaiApiKey()); }
    public String embeddingModel() { return get("embedding.model"); }
    public String embeddingApiStyle() { return getOrDefault("embedding.apiStyle", "openai"); }
    public int embeddingDimensions() { return Integer.parseInt(get("embedding.dimensions")); }
    public String chatModel() { return get("chat.model"); }
    public int chunkSize() { return Integer.parseInt(get("rag.chunkSize")); }
    public int chunkOverlap() { return Integer.parseInt(get("rag.chunkOverlap")); }
    public int topK() { return Integer.parseInt(get("rag.topK")); }
    public double similarityThreshold() { return Double.parseDouble(get("rag.similarityThreshold")); }
}
