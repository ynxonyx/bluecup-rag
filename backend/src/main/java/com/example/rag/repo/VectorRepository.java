package com.example.rag.repo;

import com.example.rag.util.VectorUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class VectorRepository {
    public record SearchResult(String source, int chunkIndex, String content, double similarity) {}

    private final String url;
    private final String user;
    private final String password;

    public VectorRepository(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initSchema() throws SQLException {
        String[] statements = {
                "CREATE EXTENSION IF NOT EXISTS vector",
                "CREATE TABLE IF NOT EXISTS chunks (" +
                        "id BIGSERIAL PRIMARY KEY, " +
                        "source TEXT NOT NULL, " +
                        "chunk_index INT NOT NULL, " +
                        "content TEXT NOT NULL, " +
                        "embedding vector(1536) NOT NULL, " +
                        "created_at TIMESTAMPTZ NOT NULL DEFAULT now())",
                "CREATE INDEX IF NOT EXISTS idx_chunks_source ON chunks(source)"
        };
        try (Connection conn = connect(); Statement stmt = conn.createStatement()) {
            for (String sql : statements) {
                stmt.execute(sql);
            }
        }
    }

    public void insert(String source, int chunkIndex, String content, float[] embedding) throws SQLException {
        String sql = "INSERT INTO chunks(source, chunk_index, content, embedding) VALUES (?, ?, ?, ?::vector)";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, source);
            ps.setInt(2, chunkIndex);
            ps.setString(3, content);
            ps.setString(4, VectorUtils.toVectorLiteral(embedding));
            ps.executeUpdate();
        }
    }

    public List<SearchResult> search(float[] queryVector, int topK, double threshold) throws SQLException {
        String sql = "SELECT source, chunk_index, content, " +
                "1 - (embedding <=> ?::vector) AS similarity " +
                "FROM chunks " +
                "WHERE 1 - (embedding <=> ?::vector) >= ? " +
                "ORDER BY embedding <=> ?::vector " +
                "LIMIT ?";
        String literal = VectorUtils.toVectorLiteral(queryVector);
        List<SearchResult> results = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, literal);
            ps.setString(2, literal);
            ps.setDouble(3, threshold);
            ps.setString(4, literal);
            ps.setInt(5, topK);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new SearchResult(
                            rs.getString("source"),
                            rs.getInt("chunk_index"),
                            rs.getString("content"),
                            rs.getDouble("similarity")
                    ));
                }
            }
        }
        return results;
    }
}
