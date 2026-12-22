package com.example.rag.repo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class ConversationRepository {
    public record ConversationSummary(long id, String title, String createdAt, String updatedAt) {}
    public record StoredMessage(long id, String role, String content, JsonNode sources, String createdAt) {}
    public record Turn(String role, String content) {}

    private final String url;
    private final String user;
    private final String password;
    private final ObjectMapper mapper;

    public ConversationRepository(String url, String user, String password, ObjectMapper mapper) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.mapper = mapper;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initSchema() throws SQLException {
        try (Connection conn = connect(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS conversations (" +
                    "id BIGSERIAL PRIMARY KEY, " +
                    "title TEXT NOT NULL, " +
                    "created_at TIMESTAMPTZ NOT NULL DEFAULT now(), " +
                    "updated_at TIMESTAMPTZ NOT NULL DEFAULT now())");
            stmt.execute("CREATE TABLE IF NOT EXISTS messages (" +
                    "id BIGSERIAL PRIMARY KEY, " +
                    "conversation_id BIGINT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE, " +
                    "role TEXT NOT NULL, " +
                    "content TEXT NOT NULL, " +
                    "sources JSONB, " +
                    "created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_conversation ON messages(conversation_id, id)");
        }
    }

    public long createConversation(String title) throws SQLException {
        String sql = "INSERT INTO conversations(title) VALUES (?) RETURNING id";
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, title);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public boolean exists(long conversationId) throws SQLException {
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM conversations WHERE id = ?")) {
            ps.setLong(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public List<ConversationSummary> listConversations() throws SQLException {
        String sql = "SELECT id, title, created_at, updated_at FROM conversations ORDER BY updated_at DESC, id DESC";
        List<ConversationSummary> results = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(new ConversationSummary(
                        rs.getLong("id"),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant().toString(),
                        rs.getTimestamp("updated_at").toInstant().toString()
                ));
            }
        }
        return results;
    }

    public List<StoredMessage> listMessages(long conversationId) throws SQLException {
        String sql = "SELECT id, role, content, sources, created_at FROM messages " +
                "WHERE conversation_id = ? ORDER BY id ASC";
        List<StoredMessage> results = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new StoredMessage(
                            rs.getLong("id"),
                            rs.getString("role"),
                            rs.getString("content"),
                            parseSources(rs.getString("sources")),
                            rs.getTimestamp("created_at").toInstant().toString()
                    ));
                }
            }
        }
        return results;
    }

    public List<Turn> recentTurns(long conversationId, int limit) throws SQLException {
        String sql = "SELECT role, content FROM (" +
                "SELECT id, role, content FROM messages WHERE conversation_id = ? ORDER BY id DESC LIMIT ?" +
                ") t ORDER BY id ASC";
        List<Turn> results = new ArrayList<>();
        try (Connection conn = connect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new Turn(rs.getString("role"), rs.getString("content")));
                }
            }
        }
        return results;
    }

    public void saveExchange(long conversationId, String question, String answer, String sourcesJson) throws SQLException {
        String insertSql = "INSERT INTO messages(conversation_id, role, content, sources) VALUES (?, ?, ?, ?::jsonb)";
        try (Connection conn = connect()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setLong(1, conversationId);
                    ps.setString(2, "user");
                    ps.setString(3, question);
                    ps.setNull(4, java.sql.Types.VARCHAR);
                    ps.addBatch();

                    ps.setLong(1, conversationId);
                    ps.setString(2, "assistant");
                    ps.setString(3, answer);
                    ps.setString(4, sourcesJson);
                    ps.addBatch();
                    ps.executeBatch();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE conversations SET updated_at = now() WHERE id = ?")) {
                    ps.setLong(1, conversationId);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public boolean deleteConversation(long conversationId) throws SQLException {
        try (Connection conn = connect();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM conversations WHERE id = ?")) {
            ps.setLong(1, conversationId);
            return ps.executeUpdate() > 0;
        }
    }

    private JsonNode parseSources(String json) {
        if (json == null || json.isBlank()) {
            return mapper.createArrayNode();
        }
        try {
            JsonNode node = mapper.readTree(json);
            return node == null ? mapper.createArrayNode() : node;
        } catch (Exception e) {
            return mapper.createArrayNode();
        }
    }
}
