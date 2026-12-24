package com.mycompany.bai4.model;

import com.mycompany.bai4.util.DatabaseConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MessageStore {

    private static final int HISTORY_LIMIT = 50;

    public record Message(
            long id,
            String type,
            String fromUser,
            String fromDisplay,
            String toUser,
            String content,
            String sentAt,
            String reactions,
            boolean recalled,
            long replyToId,
            String replySender,
            String replyPreview,
            String deliveryStatus
    ) {}

    public record ChatRoom(String roomKey, String name, String createdBy, List<String> members) {}

    public record ConvPref(String convId, boolean pinned, boolean muted) {}

    public record ServerStats(int totalUsers, int lockedUsers, int totalMessages, int totalFiles, int totalRooms) {}

    public record RoomSummary(String roomKey, String name, String createdBy, String createdAt,
                              List<String> members, int messageCount) {}

    public static long saveGroupMessage(String fromUser, String fromDisplay, String content) {
        return saveGroupMessage(fromUser, fromDisplay, content, -1L, null, null, "sent");
    }

    public static long saveGroupMessage(String fromUser, String fromDisplay, String content,
                                        long replyToId, String replySender, String replyPreview, String initialStatus) {
        return insertMessage("group", fromUser, fromDisplay, null, content,
                replyToId, replySender, replyPreview, initialStatus);
    }

    public static long savePrivateMessage(String fromUser, String fromDisplay, String toUser, String content) {
        return savePrivateMessage(fromUser, fromDisplay, toUser, content, -1L, null, null, "sent");
    }

    public static long savePrivateMessage(String fromUser, String fromDisplay, String toUser, String content,
                                          long replyToId, String replySender, String replyPreview, String initialStatus) {
        return insertMessage("private", fromUser, fromDisplay, toUser, content,
                replyToId, replySender, replyPreview, initialStatus);
    }

    public static long saveRoomMessage(String roomKey, String fromUser, String fromDisplay, String content,
                                       long replyToId, String replySender, String replyPreview, String initialStatus) {
        return insertMessage("room", fromUser, fromDisplay, roomKey, content,
                replyToId, replySender, replyPreview, initialStatus);
    }

    private static long insertMessage(String type, String fromUser, String fromDisplay, String toUser,
                                      String content, long replyToId, String replySender, String replyPreview,
                                      String initialStatus) {
        String sql = """
                INSERT INTO messages
                (type, from_user, from_display, to_user, content, reply_to_id, reply_sender, reply_preview, delivery_status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        String safeStatus = ("delivered".equals(initialStatus) || "seen".equals(initialStatus))
                ? initialStatus : "sent";
        String safePreview = (replyPreview != null && replyPreview.length() > 250)
                ? replyPreview.substring(0, 250) : replyPreview;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, type);
            ps.setString(2, fromUser);
            ps.setString(3, fromDisplay);
            if (toUser == null) ps.setNull(4, Types.VARCHAR);
            else ps.setString(4, toUser);
            ps.setString(5, content);
            if (replyToId > 0) ps.setLong(6, replyToId);
            else ps.setNull(6, Types.BIGINT);
            if (replySender == null || replySender.isBlank()) ps.setNull(7, Types.VARCHAR);
            else ps.setString(7, replySender);
            if (safePreview == null || safePreview.isBlank()) ps.setNull(8, Types.VARCHAR);
            else ps.setString(8, safePreview);
            ps.setString(9, safeStatus);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi lưu tin nhắn (" + type + "): " + e.getMessage());
        }
        return -1L;
    }

    public static Message findMessageById(long messageId) {
        String sql = """
                SELECT id, type, from_user, from_display, to_user, content, sent_at,
                       is_recalled, reply_to_id, reply_sender, reply_preview, delivery_status
                FROM messages WHERE id = ?
                """;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, messageId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapMessageRow(rs, "");
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi truy vấn messageId: " + e.getMessage());
        }
        return null;
    }

    /**
     * Thu hồi tin nhắn cho tất cả mọi người (chỉ người gửi mới được phép).
     */
    public static boolean recallMessage(long messageId, String requesterUsername) {
        if (messageId <= 0 || requesterUsername == null || requesterUsername.isBlank()) return false;
        String updSql = "UPDATE messages SET is_recalled = 1, content = '[RECALLED]' WHERE id = ? AND from_user = ? AND is_recalled = 0";
        String delReactSql = "DELETE FROM message_reactions WHERE message_id = ?";
        try (Connection conn = DatabaseConnection.getConnection()) {
            int updated;
            try (PreparedStatement ps = conn.prepareStatement(updSql)) {
                ps.setLong(1, messageId);
                ps.setString(2, requesterUsername);
                updated = ps.executeUpdate();
            }
            if (updated > 0) {
                try (PreparedStatement ps = conn.prepareStatement(delReactSql)) {
                    ps.setLong(1, messageId);
                    ps.executeUpdate();
                }
                return true;
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi thu hồi tin nhắn: " + e.getMessage());
        }
        return false;
    }

    /**
     * Xoá tin nhắn chỉ ở phía người dùng hiện tại.
     */
    public static boolean deleteMessageForUser(long messageId, String username) {
        if (messageId <= 0 || username == null || username.isBlank()) return false;
        String sql = "INSERT IGNORE INTO message_deletions (message_id, username) VALUES (?, ?)";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, messageId);
            ps.setString(2, username);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi xoá tin nhắn phía người dùng: " + e.getMessage());
        }
        return false;
    }

    public static void markMessageDelivered(long messageId) {
        if (messageId <= 0) return;
        String sql = "UPDATE messages SET delivery_status = 'delivered' WHERE id = ? AND delivery_status = 'sent'";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, messageId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi cập nhật delivered: " + e.getMessage());
        }
    }

    /**
     * Khi receiver mở lịch sử 1-1, đánh dấu các tin 'sent' từ sender -> 'delivered' và trả về MAX(id) vừa cập nhật.
     */
    public static long markPendingPrivateDelivered(String senderUser, String receiverUser) {
        String maxSql = """
                SELECT COALESCE(MAX(id), 0) FROM messages
                WHERE type = 'private' AND from_user = ? AND to_user = ? AND delivery_status = 'sent'
                """;
        String updSql = """
                UPDATE messages SET delivery_status = 'delivered'
                WHERE type = 'private' AND from_user = ? AND to_user = ? AND delivery_status = 'sent'
                """;
        try (Connection conn = DatabaseConnection.getConnection()) {
            long maxId = 0;
            try (PreparedStatement ps = conn.prepareStatement(maxSql)) {
                ps.setString(1, senderUser);
                ps.setString(2, receiverUser);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) maxId = rs.getLong(1);
                }
            }
            if (maxId > 0) {
                try (PreparedStatement ps = conn.prepareStatement(updSql)) {
                    ps.setString(1, senderUser);
                    ps.setString(2, receiverUser);
                    ps.executeUpdate();
                }
            }
            return maxId;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi markPendingPrivateDelivered: " + e.getMessage());
        }
        return 0;
    }

    /**
     * Đánh dấu các tin nhắn trong hội thoại (từ người khác gửi) là 'seen' và trả về MAX(id) vừa được seen.
     */
    public static long markConversationSeen(String convType, String convTarget, String viewerUsername) {
        if (viewerUsername == null || viewerUsername.isBlank()) return 0;
        String whereClause;
        if ("private".equalsIgnoreCase(convType)) {
            whereClause = "type = 'private' AND from_user = ? AND to_user = ? AND delivery_status <> 'seen'";
        } else if ("room".equalsIgnoreCase(convType)) {
            whereClause = "type = 'room' AND to_user = ? AND from_user <> ? AND delivery_status <> 'seen'";
        } else {
            whereClause = "type = 'group' AND from_user <> ? AND delivery_status <> 'seen'";
        }

        String maxSql = "SELECT COALESCE(MAX(id), 0) FROM messages WHERE " + whereClause;
        String updSql = "UPDATE messages SET delivery_status = 'seen' WHERE " + whereClause;

        try (Connection conn = DatabaseConnection.getConnection()) {
            long maxId = 0;
            try (PreparedStatement ps = conn.prepareStatement(maxSql)) {
                if ("private".equalsIgnoreCase(convType)) {
                    ps.setString(1, convTarget);
                    ps.setString(2, viewerUsername);
                } else if ("room".equalsIgnoreCase(convType)) {
                    ps.setString(1, convTarget);
                    ps.setString(2, viewerUsername);
                } else {
                    ps.setString(1, viewerUsername);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) maxId = rs.getLong(1);
                }
            }
            if (maxId > 0) {
                try (PreparedStatement ps = conn.prepareStatement(updSql)) {
                    if ("private".equalsIgnoreCase(convType)) {
                        ps.setString(1, convTarget);
                        ps.setString(2, viewerUsername);
                    } else if ("room".equalsIgnoreCase(convType)) {
                        ps.setString(1, convTarget);
                        ps.setString(2, viewerUsername);
                    } else {
                        ps.setString(1, viewerUsername);
                    }
                    ps.executeUpdate();
                }
            }
            return maxId;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi markConversationSeen: " + e.getMessage());
        }
        return 0;
    }

    /**
     * Thêm, cập nhật hoặc gỡ phản ứng của một người dùng trên tin nhắn.
     */
    public static synchronized String toggleReaction(long messageId, String username, String emoji) {
        if (messageId <= 0 || username == null || username.isBlank() || emoji == null || emoji.isBlank()) {
            return getReactionSummary(messageId);
        }
        String checkSql  = "SELECT emoji FROM message_reactions WHERE message_id = ? AND username = ?";
        String deleteSql = "DELETE FROM message_reactions WHERE message_id = ? AND username = ?";
        String updateSql = "UPDATE message_reactions SET emoji = ? WHERE message_id = ? AND username = ?";
        String insertSql = "INSERT INTO message_reactions (message_id, username, emoji) VALUES (?, ?, ?)";

        try (Connection conn = DatabaseConnection.getConnection()) {
            String existing = null;
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setLong(1, messageId);
                ps.setString(2, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) existing = rs.getString("emoji");
                }
            }

            if (existing != null && existing.equals(emoji)) {
                try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                    ps.setLong(1, messageId);
                    ps.setString(2, username);
                    ps.executeUpdate();
                }
            } else if (existing != null) {
                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setString(1, emoji);
                    ps.setLong(2, messageId);
                    ps.setString(3, username);
                    ps.executeUpdate();
                }
            } else {
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setLong(1, messageId);
                    ps.setString(2, username);
                    ps.setString(3, emoji);
                    ps.executeUpdate();
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi cập nhật cảm xúc (msgId=" + messageId + ", user=" + username + "): " + e.getMessage());
        }
        return getReactionSummary(messageId);
    }

    public static String getReactionSummary(long messageId) {
        if (messageId <= 0) return "";
        String sql = """
                SELECT r.emoji, r.username, COALESCE(u.display_name, r.username) AS display_name
                FROM message_reactions r
                LEFT JOIN users u ON r.username COLLATE utf8mb4_unicode_ci = u.username COLLATE utf8mb4_unicode_ci
                WHERE r.message_id = ?
                """;
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, messageId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String em   = rs.getString("emoji");
                    String user = rs.getString("username");
                    String dn   = rs.getString("display_name");
                    if (em == null || em.isEmpty()) continue;
                    String safeDn = (dn == null ? user : dn).replaceAll("[,=~|:]", " ");
                    grouped.computeIfAbsent(em, k -> new ArrayList<>())
                            .add(user + "|" + safeDn);
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi đọc danh sách cảm xúc (msgId=" + messageId + "): " + e.getMessage());
        }

        if (grouped.isEmpty()) return "";

        var entries = new ArrayList<>(grouped.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));

        StringBuilder sb = new StringBuilder();
        for (var entry : entries) {
            if (sb.length() > 0) sb.append(",");
            List<String> users = entry.getValue();
            sb.append(entry.getKey())
                    .append("=")
                    .append(users.size())
                    .append("=")
                    .append(String.join("~", users));
        }
        return sb.toString();
    }

    public static List<Message> loadGroupHistory() {
        return loadGroupHistory(null);
    }

    public static List<Message> loadGroupHistory(String viewerUsername) {
        String sql = """
                SELECT m.id, m.type, m.from_user, m.from_display, m.to_user, m.content,
                       DATE_FORMAT(m.sent_at, '%H.%i %d/%m/%Y') AS sent_at,
                       m.is_recalled, m.reply_to_id, m.reply_sender, m.reply_preview, m.delivery_status
                FROM messages m
                WHERE m.type = 'group'
                  AND NOT EXISTS (
                      SELECT 1 FROM message_deletions d
                      WHERE d.message_id = m.id AND d.username = ?
                  )
                ORDER BY m.id DESC
                LIMIT ?
                """;
        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, viewerUsername == null ? "" : viewerUsername);
            ps.setInt(2, HISTORY_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long msgId = rs.getLong("id");
                    result.add(mapMessageRow(rs, getReactionSummary(msgId)));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải lịch sử nhóm: " + e.getMessage());
        }
        java.util.Collections.reverse(result);
        return result;
    }

    public static List<Message> loadPrivateHistory(String user1, String user2) {
        String sql = """
                SELECT m.id, m.type, m.from_user, m.from_display, m.to_user, m.content,
                       DATE_FORMAT(m.sent_at, '%H.%i %d/%m/%Y') AS sent_at,
                       m.is_recalled, m.reply_to_id, m.reply_sender, m.reply_preview, m.delivery_status
                FROM messages m
                WHERE m.type = 'private'
                  AND ((m.from_user = ? AND m.to_user = ?)
                    OR (m.from_user = ? AND m.to_user = ?))
                  AND NOT EXISTS (
                      SELECT 1 FROM message_deletions d
                      WHERE d.message_id = m.id AND d.username = ?
                  )
                ORDER BY m.id DESC
                LIMIT ?
                """;
        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user1);
            ps.setString(2, user2);
            ps.setString(3, user2);
            ps.setString(4, user1);
            ps.setString(5, user1);
            ps.setInt(6, HISTORY_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long msgId = rs.getLong("id");
                    result.add(mapMessageRow(rs, getReactionSummary(msgId)));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải lịch sử riêng: " + e.getMessage());
        }
        java.util.Collections.reverse(result);
        return result;
    }

    public static List<Message> loadRoomHistory(String roomKey, String viewerUsername) {
        String sql = """
                SELECT m.id, m.type, m.from_user, m.from_display, m.to_user, m.content,
                       DATE_FORMAT(m.sent_at, '%H.%i %d/%m/%Y') AS sent_at,
                       m.is_recalled, m.reply_to_id, m.reply_sender, m.reply_preview, m.delivery_status
                FROM messages m
                WHERE m.type = 'room' AND m.to_user = ?
                  AND NOT EXISTS (
                      SELECT 1 FROM message_deletions d
                      WHERE d.message_id = m.id AND d.username = ?
                  )
                ORDER BY m.id DESC
                LIMIT ?
                """;
        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomKey);
            ps.setString(2, viewerUsername == null ? "" : viewerUsername);
            ps.setInt(3, HISTORY_LIMIT);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long msgId = rs.getLong("id");
                    result.add(mapMessageRow(rs, getReactionSummary(msgId)));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải lịch sử phòng: " + e.getMessage());
        }
        java.util.Collections.reverse(result);
        return result;
    }

    public static List<Message> loadLatestPrivateMessagesForUser(String username) {
        String sql = """
                SELECT m.id, m.type, m.from_user, m.from_display, m.to_user, m.content,
                       DATE_FORMAT(m.sent_at, '%H.%i %d/%m/%Y') AS sent_at,
                       m.is_recalled, m.reply_to_id, m.reply_sender, m.reply_preview, m.delivery_status
                FROM messages m
                INNER JOIN (
                    SELECT MAX(id) AS max_id
                    FROM messages msg
                    WHERE msg.type = 'private' AND (msg.from_user = ? OR msg.to_user = ?)
                      AND NOT EXISTS (
                          SELECT 1 FROM message_deletions d
                          WHERE d.message_id = msg.id AND d.username = ?
                      )
                    GROUP BY CASE WHEN msg.from_user = ? THEN msg.to_user ELSE msg.from_user END
                ) latest ON m.id = latest.max_id
                ORDER BY m.id ASC
                """;
        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, username);
            ps.setString(3, username);
            ps.setString(4, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapMessageRow(rs, ""));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải tin nhắn gần nhất: " + e.getMessage());
        }
        return result;
    }

    public static List<Message> loadLatestRoomMessagesForUser(String username) {
        String sql = """
                SELECT m.id, m.type, m.from_user, m.from_display, m.to_user, m.content,
                       DATE_FORMAT(m.sent_at, '%H.%i %d/%m/%Y') AS sent_at,
                       m.is_recalled, m.reply_to_id, m.reply_sender, m.reply_preview, m.delivery_status
                FROM messages m
                INNER JOIN (
                    SELECT MAX(msg.id) AS max_id
                    FROM messages msg
                    INNER JOIN chat_room_members crm
                        ON crm.room_key COLLATE utf8mb4_unicode_ci = msg.to_user COLLATE utf8mb4_unicode_ci
                    WHERE msg.type = 'room' AND crm.username = ?
                      AND NOT EXISTS (
                          SELECT 1 FROM message_deletions d
                          WHERE d.message_id = msg.id AND d.username = ?
                      )
                    GROUP BY msg.to_user
                ) latest ON m.id = latest.max_id
                ORDER BY m.id ASC
                """;
        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapMessageRow(rs, ""));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải preview phòng: " + e.getMessage());
        }
        return result;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Nhóm chat tùy chọn thành viên (Custom Rooms)
    // ══════════════════════════════════════════════════════════════════════════

    public static synchronized ChatRoom createRoom(String name, String createdBy, List<String> members) {
        if (name == null || name.isBlank() || createdBy == null || createdBy.isBlank()) return null;
        Set<String> uniqueMembers = new LinkedHashSet<>();
        uniqueMembers.add(createdBy.trim());
        if (members != null) {
            for (String m : members) {
                if (m != null && !m.isBlank()) uniqueMembers.add(m.trim());
            }
        }

        String insertRoom = "INSERT INTO chat_rooms (room_key, name, created_by) VALUES (?, ?, ?)";
        String updKey     = "UPDATE chat_rooms SET room_key = ? WHERE id = ?";
        String insertMem  = "INSERT IGNORE INTO chat_room_members (room_key, username) VALUES (?, ?)";

        try (Connection conn = DatabaseConnection.getConnection()) {
            long roomId = -1L;
            String tempKey = "ROOM_TMP_" + System.nanoTime();
            try (PreparedStatement ps = conn.prepareStatement(insertRoom, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, tempKey);
                ps.setString(2, name.trim());
                ps.setString(3, createdBy.trim());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) roomId = rs.getLong(1);
                }
            }
            if (roomId <= 0) return null;
            String roomKey = "ROOM_" + roomId;
            try (PreparedStatement ps = conn.prepareStatement(updKey)) {
                ps.setString(1, roomKey);
                ps.setLong(2, roomId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(insertMem)) {
                for (String member : uniqueMembers) {
                    ps.setString(1, roomKey);
                    ps.setString(2, member);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return new ChatRoom(roomKey, name.trim(), createdBy.trim(), new ArrayList<>(uniqueMembers));
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tạo nhóm chat: " + e.getMessage());
        }
        return null;
    }

    public static List<ChatRoom> loadRoomsForUser(String username) {
        List<ChatRoom> rooms = new ArrayList<>();
        String sql = """
                SELECT r.room_key, r.name, r.created_by
                FROM chat_rooms r
                INNER JOIN chat_room_members crm ON r.room_key = crm.room_key
                WHERE crm.username = ?
                ORDER BY r.id ASC
                """;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String rk = rs.getString("room_key");
                    rooms.add(new ChatRoom(
                            rk,
                            rs.getString("name"),
                            rs.getString("created_by"),
                            getRoomMembers(rk)
                    ));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải danh sách nhóm: " + e.getMessage());
        }
        return rooms;
    }

    public static List<String> getRoomMembers(String roomKey) {
        List<String> members = new ArrayList<>();
        String sql = "SELECT username FROM chat_room_members WHERE room_key = ? ORDER BY joined_at ASC";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomKey);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) members.add(rs.getString("username"));
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi đọc thành viên nhóm: " + e.getMessage());
        }
        return members;
    }

    public static boolean isRoomMember(String roomKey, String username) {
        String sql = "SELECT 1 FROM chat_room_members WHERE room_key = ? AND username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomKey);
            ps.setString(2, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi kiểm tra thành viên nhóm: " + e.getMessage());
        }
        return false;
    }

    public static String getRoomName(String roomKey) {
        if (roomKey == null || roomKey.isBlank()) return null;
        String sql = "SELECT name FROM chat_rooms WHERE room_key = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roomKey);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("name");
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi đọc tên nhóm: " + e.getMessage());
        }
        return null;
    }

    public static synchronized List<String> addRoomMembers(String roomKey, List<String> membersToAdd) {
        if (roomKey == null || roomKey.isBlank() || membersToAdd == null || membersToAdd.isEmpty()) {
            return List.of();
        }
        Set<String> uniqueCandidates = new LinkedHashSet<>();
        for (String m : membersToAdd) {
            if (m != null && !m.isBlank()) {
                uniqueCandidates.add(m.trim());
            }
        }
        if (uniqueCandidates.isEmpty()) return List.of();

        List<String> actuallyAdded = new ArrayList<>();
        String sql = "INSERT IGNORE INTO chat_room_members (room_key, username) VALUES (?, ?)";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (String member : uniqueCandidates) {
                ps.setString(1, roomKey);
                ps.setString(2, member);
                if (ps.executeUpdate() > 0) {
                    actuallyAdded.add(member);
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi thêm thành viên nhóm: " + e.getMessage());
        }
        return actuallyAdded;
    }

    public static synchronized boolean leaveRoom(String roomKey, String username) {
        if (roomKey == null || roomKey.isBlank() || username == null || username.isBlank()) {
            return false;
        }
        String delMember = "DELETE FROM chat_room_members WHERE room_key = ? AND username = ?";
        String delPref   = "DELETE FROM user_conv_prefs WHERE username = ? AND conv_id = ?";
        String delRoom   = "DELETE FROM chat_rooms WHERE room_key = ?";
        try (Connection conn = DatabaseConnection.getConnection()) {
            int affected;
            try (PreparedStatement ps = conn.prepareStatement(delMember)) {
                ps.setString(1, roomKey);
                ps.setString(2, username);
                affected = ps.executeUpdate();
            }
            if (affected <= 0) return false;

            try (PreparedStatement ps = conn.prepareStatement(delPref)) {
                ps.setString(1, username);
                ps.setString(2, roomKey);
                ps.executeUpdate();
            }
            if (getRoomMembers(roomKey).isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(delRoom)) {
                    ps.setString(1, roomKey);
                    ps.executeUpdate();
                }
            }
            return true;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi rời nhóm: " + e.getMessage());
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Ghim hội thoại & Tắt thông báo (User Conversation Prefs)
    // ══════════════════════════════════════════════════════════════════════════

    public static void saveConvPref(String username, String convId, boolean pinned, boolean muted) {
        if (username == null || username.isBlank() || convId == null || convId.isBlank()) return;
        String sql = """
                INSERT INTO user_conv_prefs (username, conv_id, pinned, muted)
                VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE pinned = VALUES(pinned), muted = VALUES(muted)
                """;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, convId);
            ps.setBoolean(3, pinned);
            ps.setBoolean(4, muted);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi lưu tùy chọn hội thoại: " + e.getMessage());
        }
    }

    public static List<ConvPref> loadConvPrefs(String username) {
        List<ConvPref> list = new ArrayList<>();
        String sql = "SELECT conv_id, pinned, muted FROM user_conv_prefs WHERE username = ? ORDER BY updated_at ASC";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ConvPref(
                            rs.getString("conv_id"),
                            rs.getBoolean("pinned"),
                            rs.getBoolean("muted")
                    ));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải tùy chọn hội thoại: " + e.getMessage());
        }
        return list;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Thống kê, Quản trị nhóm & Kiểm duyệt tin nhắn (Server Admin)
    // ══════════════════════════════════════════════════════════════════════════

    public static ServerStats getServerStats() {
        try (Connection conn = DatabaseConnection.getConnection()) {
            int users = queryCount(conn, "SELECT COUNT(*) FROM users");
            int locked = queryCount(conn, "SELECT COUNT(*) FROM users WHERE COALESCE(is_locked, 0) = 1");
            int msgs = queryCount(conn, "SELECT COUNT(*) FROM messages");
            int files = queryCount(conn, "SELECT COUNT(*) FROM messages WHERE content LIKE '[FILE_DATA]:%'");
            int rooms = queryCount(conn, "SELECT COUNT(*) FROM chat_rooms");
            return new ServerStats(users, locked, msgs, files, rooms);
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi thống kê server: " + e.getMessage());
        }
        return new ServerStats(0, 0, 0, 0, 0);
    }

    private static int queryCount(Connection conn, String sql) {
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (SQLException ignored) {}
        return 0;
    }

    public static List<RoomSummary> loadAllRoomsWithStats() {
        List<RoomSummary> rooms = new ArrayList<>();
        String sql = """
                SELECT r.room_key, r.name, r.created_by,
                       COALESCE(DATE_FORMAT(r.created_at, '%d/%m/%Y %H:%i'), '—') AS created_at,
                       (SELECT COUNT(*) FROM messages m
                        WHERE m.type = 'room'
                          AND m.to_user COLLATE utf8mb4_unicode_ci = r.room_key COLLATE utf8mb4_unicode_ci) AS msg_count
                FROM chat_rooms r
                ORDER BY r.id ASC
                """;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String rk = rs.getString("room_key");
                rooms.add(new RoomSummary(
                        rk,
                        rs.getString("name"),
                        rs.getString("created_by"),
                        rs.getString("created_at"),
                        getRoomMembers(rk),
                        rs.getInt("msg_count")
                ));
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tải danh sách nhóm admin: " + e.getMessage());
        }
        return rooms;
    }

    public static synchronized boolean renameRoom(String roomKey, String newName) {
        if (roomKey == null || roomKey.isBlank() || newName == null || newName.isBlank()) return false;
        String sql = "UPDATE chat_rooms SET name = ? WHERE room_key = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newName.trim());
            ps.setString(2, roomKey);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi đổi tên nhóm: " + e.getMessage());
        }
        return false;
    }

    public static synchronized boolean removeRoomMember(String roomKey, String username) {
        if (roomKey == null || roomKey.isBlank() || username == null || username.isBlank()) return false;
        String delMem = "DELETE FROM chat_room_members WHERE room_key = ? AND username = ?";
        String delPref = "DELETE FROM user_conv_prefs WHERE username = ? AND conv_id = ?";
        try (Connection conn = DatabaseConnection.getConnection()) {
            int affected;
            try (PreparedStatement ps = conn.prepareStatement(delMem)) {
                ps.setString(1, roomKey);
                ps.setString(2, username);
                affected = ps.executeUpdate();
            }
            if (affected > 0) {
                try (PreparedStatement ps = conn.prepareStatement(delPref)) {
                    ps.setString(1, username);
                    ps.setString(2, roomKey);
                    ps.executeUpdate();
                }
            }
            return affected > 0;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi xóa thành viên khỏi nhóm: " + e.getMessage());
        }
        return false;
    }

    public static synchronized List<String> dissolveRoom(String roomKey) {
        if (roomKey == null || roomKey.isBlank()) return List.of();
        List<String> previousMembers = getRoomMembers(roomKey);
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM chat_room_members WHERE room_key = ?")) {
                ps.setString(1, roomKey);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM user_conv_prefs WHERE conv_id = ?")) {
                ps.setString(1, roomKey);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM messages WHERE type = 'room' AND to_user = ?")) {
                ps.setString(1, roomKey);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM chat_rooms WHERE room_key = ?")) {
                ps.setString(1, roomKey);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi giải tán nhóm: " + e.getMessage());
        }
        return previousMembers;
    }

    public static List<Message> searchMessagesAdmin(String keyword, String typeFilter, String senderFilter, int limit) {
        int safeLimit = Math.max(1, Math.min(500, limit));
        StringBuilder sb = new StringBuilder("""
                SELECT id, type, from_user, from_display, to_user,
                       CASE WHEN content LIKE '[FILE_DATA]:%'
                            THEN CONCAT('[Tệp] ', SUBSTRING_INDEX(SUBSTRING(content, 13), ':', 1))
                            ELSE LEFT(content, 300)
                       END AS content,
                       DATE_FORMAT(sent_at, '%H:%i %d/%m/%Y') AS sent_at,
                       is_recalled, reply_to_id, reply_sender, reply_preview, delivery_status
                FROM messages
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        if (typeFilter != null && ("group".equals(typeFilter) || "private".equals(typeFilter) || "room".equals(typeFilter))) {
            sb.append(" AND type = ?");
            params.add(typeFilter);
        }
        if (senderFilter != null && !senderFilter.isBlank()) {
            sb.append(" AND (from_user LIKE ? OR from_display LIKE ?)");
            String p = "%" + senderFilter.trim() + "%";
            params.add(p);
            params.add(p);
        }
        if (keyword != null && !keyword.isBlank()) {
            sb.append(" AND (CASE WHEN content LIKE '[FILE_DATA]:%' THEN SUBSTRING_INDEX(SUBSTRING(content, 13), ':', 1) ELSE content END LIKE ?)");
            params.add("%" + keyword.trim() + "%");
        }
        sb.append(" ORDER BY id DESC LIMIT ?");
        params.add(safeLimit);

        List<Message> result = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sb.toString())) {
            for (int i = 0; i < params.size(); i++) {
                Object val = params.get(i);
                if (val instanceof Integer n) ps.setInt(i + 1, n);
                else ps.setString(i + 1, String.valueOf(val));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapMessageRow(rs, ""));
                }
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi tra cứu tin nhắn admin: " + e.getMessage());
        }
        return result;
    }

    public static synchronized boolean adminRecallMessage(long messageId) {
        String sql = "UPDATE messages SET is_recalled = 1, content = '[RECALLED]' WHERE id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, messageId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi thu hồi tin nhắn admin: " + e.getMessage());
        }
        return false;
    }

    public static synchronized boolean adminHardDeleteMessage(long messageId) {
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM message_reactions WHERE message_id = ?")) {
                ps.setLong(1, messageId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM message_deletions WHERE message_id = ?")) {
                ps.setLong(1, messageId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM messages WHERE id = ?")) {
                ps.setLong(1, messageId);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            System.err.println("[MessageStore] Lỗi xóa vĩnh viễn tin nhắn: " + e.getMessage());
        }
        return false;
    }

    private static Message mapMessageRow(ResultSet rs, String reactions) throws SQLException {
        long replyId = rs.getLong("reply_to_id");
        if (rs.wasNull()) replyId = -1L;
        String status = rs.getString("delivery_status");
        if (status == null || status.isBlank()) status = "sent";
        return new Message(
                rs.getLong("id"),
                rs.getString("type"),
                rs.getString("from_user"),
                rs.getString("from_display"),
                rs.getString("to_user"),
                rs.getString("content"),
                rs.getString("sent_at"),
                reactions,
                rs.getBoolean("is_recalled"),
                replyId,
                rs.getString("reply_sender"),
                rs.getString("reply_preview"),
                status
        );
    }
}
