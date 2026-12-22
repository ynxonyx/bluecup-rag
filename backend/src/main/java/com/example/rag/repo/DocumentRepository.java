package com.example.rag.repo;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class DocumentRepository {
    public record DocumentRecord(long id, String filename, int chunksCount, String createdAt) {}
    public record DocumentDetail(long id, String filename, String content, int chunksCount, String createdAt) {}

    private final String url;
    private final String user;
    private final String password;

    public DocumentRepository(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initSchema() throws SQLException {
        try (Connection conn = connect(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS documents (" +
                    "id BIGSERIAL PRIMARY KEY, " +
                    "filename TEXT NOT NULL UNIQUE, " +
                    "content TEXT NOT NULL DEFAULT '', " +
                    "chunks_count INT NOT NULL, " +
                    "created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
            stmt.execute("ALTER TABLE documents ADD COLUMN IF NOT EXISTS content TEXT NOT NULL DEFAULT ''");
        }
    }

    public void upsert(String filename, String content, int chunksCount) throws SQLException {
        String sql = "INSERT INTO documents(filename, content, chunks_count) VALUES (?, ?, ?) " +
                "ON CONFLICT (filename) DO UPDATE SET content = EXCLUDED.content, " +
                "chunks_count = EXCLUDED.chunks_count, created_at = now()";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, filename);
            ps.setString(2, content);
            ps.setInt(3, chunksCount);
            ps.executeUpdate();
        }
    }

    public List<DocumentRecord> list() throws SQLException {
        String sql = "SELECT id, filename, chunks_count, created_at FROM documents ORDER BY created_at DESC, id DESC";
        List<DocumentRecord> results = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(new DocumentRecord(
                        rs.getLong("id"),
                        rs.getString("filename"),
                        rs.getInt("chunks_count"),
                        rs.getTimestamp("created_at").toInstant().toString()
                ));
            }
        }
        return results;
    }

    public DocumentDetail findById(long id) throws SQLException {
        String sql = "SELECT id, filename, content, chunks_count, created_at FROM documents WHERE id = ?";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String filename = rs.getString("filename");
                String content = rs.getString("content");
                if (content == null || content.isEmpty()) {
                    content = reconstructContent(conn, filename);
                }
                return new DocumentDetail(
                        rs.getLong("id"),
                        filename,
                        content,
                        rs.getInt("chunks_count"),
                        rs.getTimestamp("created_at").toInstant().toString()
                );
            }
        }
    }

    private String reconstructContent(Connection conn, String filename) throws SQLException {
        String sql = "SELECT content FROM chunks WHERE source = ? ORDER BY chunk_index ASC";
        StringBuilder sb = new StringBuilder();
        String prev = null;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, filename);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String chunk = rs.getString(1);
                    if (prev == null) {
                        sb.append(chunk);
                    } else {
                        int max = Math.min(prev.length(), chunk.length());
                        int overlap = 0;
                        for (int k = max; k > 0; k--) {
                            if (prev.endsWith(chunk.substring(0, k))) {
                                overlap = k;
                                break;
                            }
                        }
                        sb.append(chunk.substring(overlap));
                    }
                    prev = chunk;
                }
            }
        }
        return sb.toString();
    }

    public boolean existsByFilename(String filename) throws SQLException {
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM documents WHERE filename = ?")) {
            ps.setString(1, filename);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean updateDocument(long id, String oldFilename, String newFilename,
                                  String content, int chunksCount) throws SQLException {
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                if (!oldFilename.equals(newFilename)) {
                    try (PreparedStatement ps = conn.prepareStatement("DELETE FROM chunks WHERE source = ?")) {
                        ps.setString(1, oldFilename);
                        ps.executeUpdate();
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE documents SET filename = ?, content = ?, chunks_count = ?, created_at = now() WHERE id = ?")) {
                    ps.setString(1, newFilename);
                    ps.setString(2, content);
                    ps.setInt(3, chunksCount);
                    ps.setLong(4, id);
                    int updated = ps.executeUpdate();
                    conn.commit();
                    return updated > 0;
                }
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public boolean deleteDocument(long id) throws SQLException {
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                String filename = null;
                try (PreparedStatement ps = conn.prepareStatement("SELECT filename FROM documents WHERE id = ?")) {
                    ps.setLong(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            filename = rs.getString(1);
                        }
                    }
                }
                if (filename == null) {
                    conn.rollback();
                    return false;
                }
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM chunks WHERE source = ?")) {
                    ps.setString(1, filename);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM documents WHERE id = ?")) {
                    ps.setLong(1, id);
                    ps.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        }
    }
}
