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
    private final int dimensions;

    public VectorRepository(String url, String user, String password, int dimensions) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.dimensions = dimensions;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initSchema() throws SQLException {
        try (Connection conn = connect(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE EXTENSION IF NOT EXISTS vector");
            reconcileEmbeddingDimension(conn);
            stmt.execute("CREATE TABLE IF NOT EXISTS chunks (" +
                    "id BIGSERIAL PRIMARY KEY, " +
                    "source TEXT NOT NULL, " +
                    "chunk_index INT NOT NULL, " +
                    "content TEXT NOT NULL, " +
                    "embedding vector(" + dimensions + ") NOT NULL, " +
                    "created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_chunks_source ON chunks(source)");
        }
    }

    private void reconcileEmbeddingDimension(Connection conn) throws SQLException {
        String existingDim = null;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT a.atttypmod FROM pg_attribute a JOIN pg_class c ON a.attrelid = c.oid " +
                        "WHERE c.relname = 'chunks' AND a.attname = 'embedding' AND a.attnum > 0 AND NOT a.attisdropped");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                existingDim = rs.getString(1);
            }
        }
        if (existingDim == null || existingDim.equals(String.valueOf(dimensions))) {
            return;
        }
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery("SELECT count(*) FROM chunks")) {
            rs.next();
            if (rs.getLong(1) > 0) {
                throw new IllegalStateException("chunks.embedding dimension is " + existingDim
                        + ", but embedding.dimensions=" + dimensions + "; table is not empty, migrate manually");
            }
            stmt.execute("DROP TABLE chunks");
        }
    }

    public void replaceSource(String source, List<String> chunks, List<float[]> embeddings) throws SQLException {
        String insertSql = "INSERT INTO chunks(source, chunk_index, content, embedding) VALUES (?, ?, ?, ?::vector)";
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM chunks WHERE source = ?")) {
                    del.setString(1, source);
                    del.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    for (int i = 0; i < chunks.size(); i++) {
                        ps.setString(1, source);
                        ps.setInt(2, i);
                        ps.setString(3, chunks.get(i));
                        ps.setString(4, VectorUtils.toVectorLiteral(embeddings.get(i)));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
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
