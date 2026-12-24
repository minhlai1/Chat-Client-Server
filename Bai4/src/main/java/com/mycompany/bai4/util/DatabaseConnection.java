package com.mycompany.bai4.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseConnection {

    private static final String URL  = "jdbc:mysql://localhost:3306/chatapp"
            + "?serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true"
            + "&useUnicode=true&characterEncoding=UTF-8&connectionCollation=utf8mb4_unicode_ci";
    private static final String USER = "root";
    private static final String PASS = "12345";

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    public static void initSchema() {
        String sqlUsers = """
                CREATE TABLE IF NOT EXISTS users (
                    username      VARCHAR(50)  NOT NULL PRIMARY KEY,
                    password_hash VARCHAR(64)  NOT NULL,
                    display_name  VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
                    avatar_base64 LONGTEXT     NULL,
                    is_locked     TINYINT(1)   NOT NULL DEFAULT 0,
                    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    last_login    DATETIME     NULL
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlMessages = """
                CREATE TABLE IF NOT EXISTS messages (
                    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
                    type            ENUM('group','private','room') NOT NULL DEFAULT 'group',
                    from_user       VARCHAR(50)  NOT NULL,
                    from_display    VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
                    to_user         VARCHAR(50)  NULL,
                    content         LONGTEXT     CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
                    sent_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    is_recalled     TINYINT(1)   NOT NULL DEFAULT 0,
                    reply_to_id     BIGINT       NULL,
                    reply_sender    VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL,
                    reply_preview   VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL,
                    delivery_status ENUM('sent','delivered','seen') NOT NULL DEFAULT 'sent'
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlReactions = """
                CREATE TABLE IF NOT EXISTS message_reactions (
                    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
                    message_id BIGINT      NOT NULL,
                    username   VARCHAR(50) NOT NULL,
                    emoji      VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
                    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    UNIQUE KEY uq_msg_user (message_id, username),
                    INDEX idx_reaction_msg (message_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlDeletions = """
                CREATE TABLE IF NOT EXISTS message_deletions (
                    message_id BIGINT      NOT NULL,
                    username   VARCHAR(50) NOT NULL,
                    deleted_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (message_id, username)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlRooms = """
                CREATE TABLE IF NOT EXISTS chat_rooms (
                    id         BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
                    room_key   VARCHAR(64)  NOT NULL UNIQUE,
                    name       VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
                    created_by VARCHAR(50)  NOT NULL,
                    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlRoomMembers = """
                CREATE TABLE IF NOT EXISTS chat_room_members (
                    room_key  VARCHAR(64) NOT NULL,
                    username  VARCHAR(50) NOT NULL,
                    joined_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (room_key, username),
                    INDEX idx_crm_user (username)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String sqlConvPrefs = """
                CREATE TABLE IF NOT EXISTS user_conv_prefs (
                    username   VARCHAR(50) NOT NULL,
                    conv_id    VARCHAR(64) NOT NULL,
                    pinned     TINYINT(1)  NOT NULL DEFAULT 0,
                    muted      TINYINT(1)  NOT NULL DEFAULT 0,
                    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                    PRIMARY KEY (username, conv_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE utf8mb4_unicode_ci;
                """;

        String[] safeMigrations = {
                "ALTER TABLE users CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci",
                "ALTER TABLE users ADD COLUMN avatar_base64 LONGTEXT NULL",
                "ALTER TABLE messages CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci",
                "ALTER TABLE messages MODIFY type ENUM('group','private','room') NOT NULL DEFAULT 'group'",
                "ALTER TABLE messages MODIFY content LONGTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL",
                "ALTER TABLE messages MODIFY from_display VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL",
                "ALTER TABLE messages ADD COLUMN is_recalled TINYINT(1) NOT NULL DEFAULT 0",
                "ALTER TABLE messages ADD COLUMN reply_to_id BIGINT NULL",
                "ALTER TABLE messages ADD COLUMN reply_sender VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL",
                "ALTER TABLE messages ADD COLUMN reply_preview VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL",
                "ALTER TABLE messages ADD COLUMN delivery_status ENUM('sent','delivered','seen') NOT NULL DEFAULT 'sent'",
                "ALTER TABLE message_reactions CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci",
                "ALTER TABLE message_reactions MODIFY emoji VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL",
                "ALTER TABLE message_reactions ADD COLUMN created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP",
                "ALTER TABLE message_reactions ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP",
                "ALTER TABLE message_reactions ADD UNIQUE KEY uq_msg_user (message_id, username)",
                "ALTER TABLE message_reactions ADD INDEX idx_reaction_msg (message_id)",
                "ALTER TABLE users ADD COLUMN is_locked TINYINT(1) NOT NULL DEFAULT 0",
                "ALTER TABLE users ADD COLUMN created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP",
                "ALTER TABLE users ADD COLUMN last_login DATETIME NULL"
        };

        try (Connection conn = getConnection();
             Statement  stmt = conn.createStatement()) {
            stmt.execute("SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci");
            stmt.execute(sqlUsers);
            stmt.execute(sqlMessages);
            stmt.execute(sqlReactions);
            stmt.execute(sqlDeletions);
            stmt.execute(sqlRooms);
            stmt.execute(sqlRoomMembers);
            stmt.execute(sqlConvPrefs);

            for (String alterSql : safeMigrations) {
                try {
                    stmt.execute(alterSql);
                } catch (SQLException ignored) {
                    // Cột hoặc index đã tồn tại từ trước -> bỏ qua an toàn
                }
            }
            System.out.println("[DB] Schema khởi tạo thành công (utf8mb4 + đầy đủ bảng mở rộng).");
        } catch (SQLException e) {
            System.err.println("[DB] Lỗi khởi tạo schema: " + e.getMessage());
        }
    }
}
