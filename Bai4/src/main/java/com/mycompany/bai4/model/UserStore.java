package com.mycompany.bai4.model;

import com.mycompany.bai4.util.DatabaseConnection;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class UserStore {

    public record UserRecord(
            String username,
            String displayName,
            boolean locked,
            boolean hasAvatar,
            String createdAt,
            String lastLogin,
            int messageCount
    ) {}

    public UserStore() {
        // Tạo bảng nếu chưa có
        DatabaseConnection.initSchema();
    }

    /**
     * Đăng ký người dùng mới.
     * @return true nếu đăng ký thành công, false nếu username đã tồn tại.
     */
    public synchronized boolean register(String username, String plainPassword, String displayName) {
        if (username == null || username.isBlank()) return false;
        if (exists(username)) return false;

        String dn  = (displayName == null || displayName.isBlank()) ? username : displayName.trim();
        String sql = "INSERT INTO users (username, password_hash, display_name) VALUES (?, ?, ?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, hash(plainPassword));
            ps.setString(3, dn);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi đăng ký: " + e.getMessage());
            return false;
        }
    }

    /**
     * Kiểm tra thông tin đăng nhập.
     */
    public boolean login(String username, String plainPassword) {
        String sql = "SELECT password_hash FROM users WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("password_hash").equals(hash(plainPassword));
                }
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi đăng nhập: " + e.getMessage());
        }
        return false;
    }

    /**
     * Lấy display name của người dùng.
     */
    public String getDisplayName(String username) {
        String sql = "SELECT display_name FROM users WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("display_name");
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi lấy display name: " + e.getMessage());
        }
        return username;
    }

    /**
     * Cập nhật tên hiển thị của người dùng.
     */
    public boolean updateDisplayName(String username, String newDisplayName) {
        if (username == null || username.isBlank() || newDisplayName == null || newDisplayName.isBlank()) {
            return false;
        }
        String sql = "UPDATE users SET display_name = ? WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newDisplayName.trim());
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi cập nhật tên hiển thị: " + e.getMessage());
        }
        return false;
    }

    /**
     * Đổi mật khẩu sau khi xác thực mật khẩu hiện tại.
     */
    public boolean updatePassword(String username, String oldPlainPassword, String newPlainPassword) {
        if (username == null || username.isBlank()
                || oldPlainPassword == null || newPlainPassword == null
                || newPlainPassword.length() < 6) {
            return false;
        }
        if (!login(username, oldPlainPassword)) {
            return false;
        }
        String sql = "UPDATE users SET password_hash = ? WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, hash(newPlainPassword));
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi đổi mật khẩu: " + e.getMessage());
        }
        return false;
    }

    /**
     * Cập nhật ảnh đại diện (Base64 PNG) cho người dùng.
     */
    public boolean updateAvatar(String username, String avatarBase64) {
        if (username == null || username.isBlank()) return false;
        String sql = "UPDATE users SET avatar_base64 = ? WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, avatarBase64);
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi cập nhật avatar: " + e.getMessage());
        }
        return false;
    }

    /**
     * Lấy ảnh đại diện (Base64) của một người dùng.
     */
    public String getAvatar(String username) {
        String sql = "SELECT avatar_base64 FROM users WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("avatar_base64");
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi lấy avatar: " + e.getMessage());
        }
        return null;
    }

    /**
     * Lấy toàn bộ ảnh đại diện đã lưu (username -> avatarBase64).
     */
    public Map<String, String> getAllAvatars() {
        Map<String, String> map = new LinkedHashMap<>();
        String sql = "SELECT username, avatar_base64 FROM users WHERE avatar_base64 IS NOT NULL AND avatar_base64 <> ''";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getString("username"), rs.getString("avatar_base64"));
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi tải danh sách avatar: " + e.getMessage());
        }
        return map;
    }

    /**
     * Lấy toàn bộ danh sách tài khoản đã đăng ký: {displayName, username}.
     */
    public List<String[]> getAllUsers() {
        List<String[]> list = new ArrayList<>();
        String sql = "SELECT display_name, username FROM users ORDER BY display_name ASC, username ASC";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new String[]{rs.getString("display_name"), rs.getString("username")});
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi tải danh sách người dùng: " + e.getMessage());
        }
        return list;
    }

    /**
     * Kiểm tra username đã tồn tại chưa.
     */
    public boolean exists(String username) {
        String sql = "SELECT 1 FROM users WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi kiểm tra tồn tại: " + e.getMessage());
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Quản trị tài khoản phía Server
    // -------------------------------------------------------------------------

    public boolean isDatabaseReachable() {
        try (Connection conn = DatabaseConnection.getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    public List<UserRecord> getAllUserDetails() {
        List<UserRecord> list = new ArrayList<>();
        String sql = """
                SELECT u.username, u.display_name,
                       COALESCE(u.is_locked, 0) AS is_locked,
                       (u.avatar_base64 IS NOT NULL AND u.avatar_base64 <> '') AS has_avatar,
                       COALESCE(DATE_FORMAT(u.created_at, '%d/%m/%Y %H:%i'), '—') AS created_at,
                       COALESCE(DATE_FORMAT(u.last_login, '%d/%m/%Y %H:%i'), 'Chưa đăng nhập') AS last_login,
                       (SELECT COUNT(*) FROM messages m WHERE m.from_user = u.username) AS msg_count
                FROM users u
                ORDER BY u.username ASC
                """;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new UserRecord(
                        rs.getString("username"),
                        rs.getString("display_name"),
                        rs.getBoolean("is_locked"),
                        rs.getBoolean("has_avatar"),
                        rs.getString("created_at"),
                        rs.getString("last_login"),
                        rs.getInt("msg_count")
                ));
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi tải chi tiết tài khoản: " + e.getMessage());
        }
        return list;
    }

    public boolean isLocked(String username) {
        if (username == null || username.isBlank()) return false;
        String sql = "SELECT COALESCE(is_locked, 0) FROM users WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1) != 0;
            }
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi kiểm tra trạng thái khóa: " + e.getMessage());
        }
        return false;
    }

    public void recordLastLogin(String username) {
        if (username == null || username.isBlank()) return;
        String sql = "UPDATE users SET last_login = CURRENT_TIMESTAMP WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi cập nhật last_login: " + e.getMessage());
        }
    }

    public boolean setLocked(String username, boolean locked) {
        if (username == null || username.isBlank()) return false;
        String sql = "UPDATE users SET is_locked = ? WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, locked ? 1 : 0);
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi khóa/mở khóa tài khoản: " + e.getMessage());
        }
        return false;
    }

    public boolean resetPassword(String username, String newPlainPassword) {
        if (username == null || username.isBlank() || newPlainPassword == null || newPlainPassword.length() < 6) {
            return false;
        }
        String sql = "UPDATE users SET password_hash = ? WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, hash(newPlainPassword));
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi đặt lại mật khẩu: " + e.getMessage());
        }
        return false;
    }

    public boolean clearAvatar(String username) {
        if (username == null || username.isBlank()) return false;
        String sql = "UPDATE users SET avatar_base64 = NULL WHERE username = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi xóa avatar: " + e.getMessage());
        }
        return false;
    }

    public synchronized boolean deleteUser(String username, boolean deleteMessages) {
        if (username == null || username.isBlank()) return false;
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM chat_room_members WHERE username = ?")) {
                ps.setString(1, username);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM user_conv_prefs WHERE username = ?")) {
                ps.setString(1, username);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM message_reactions WHERE username = ?")) {
                ps.setString(1, username);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM message_deletions WHERE username = ?")) {
                ps.setString(1, username);
                ps.executeUpdate();
            }
            if (deleteMessages) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM messages WHERE from_user = ? OR (type = 'private' AND to_user = ?)")) {
                    ps.setString(1, username);
                    ps.setString(2, username);
                    ps.executeUpdate();
                }
            }
            int affected;
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE username = ?")) {
                ps.setString(1, username);
                affected = ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE r FROM chat_rooms r LEFT JOIN chat_room_members m ON r.room_key = m.room_key WHERE m.room_key IS NULL")) {
                ps.executeUpdate();
            }
            return affected > 0;
        } catch (SQLException e) {
            System.err.println("[UserStore] Lỗi xóa tài khoản: " + e.getMessage());
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Utility
    // -------------------------------------------------------------------------
    public static String hash(String plain) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(plain.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 không khả dụng", e);
        }
    }
}
