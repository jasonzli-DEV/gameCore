package com.jasonzli.gameCore.database;

import com.jasonzli.gameCore.GameCore;

import java.io.File;
import java.sql.*;
import java.util.UUID;
import java.util.logging.Level;

public class DatabaseManager {

    private final GameCore plugin;
    private Connection connection;

    public DatabaseManager(GameCore plugin) {
        this.plugin = plugin;
    }

    public void initialize() {
        try {
            Class.forName("com.jasonzli.gameCore.shaded.h2.Driver");
            File dbFile = new File(plugin.getDataFolder(), "data");
            String url = "jdbc:h2:" + dbFile.getAbsolutePath() + ";AUTO_RECONNECT=TRUE;DB_CLOSE_ON_EXIT=FALSE";
            connection = DriverManager.getConnection(url, "sa", "");
            createTables();
            plugin.getLogger().info("Database connected successfully.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to connect to database!", e);
        }
    }

    private void createTables() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS players (
                    uuid VARCHAR(36) PRIMARY KEY,
                    username VARCHAR(16) NOT NULL,
                    xp BIGINT DEFAULT 0,
                    level INT DEFAULT 1,
                    chat_color VARCHAR(30) DEFAULT 'WHITE',
                    trail VARCHAR(30) DEFAULT 'NONE',
                    aura VARCHAR(30) DEFAULT 'NONE',
                    last_seen TIMESTAMP DEFAULT NOW()
                )
            """);
            // Migration: add chat_tag column if upgrading from older schema
            stmt.execute(
                "ALTER TABLE players ADD COLUMN IF NOT EXISTS chat_tag VARCHAR(30) DEFAULT 'NONE'");
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS stats (
                    uuid VARCHAR(36) PRIMARY KEY,
                    games_played INT DEFAULT 0,
                    games_won INT DEFAULT 0,
                    spleef_wins INT DEFAULT 0,
                    tntrun_wins INT DEFAULT 0,
                    hideandseek_wins INT DEFAULT 0
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS friends (
                    user_a VARCHAR(36) NOT NULL,
                    user_b VARCHAR(36) NOT NULL,
                    created_at TIMESTAMP DEFAULT NOW(),
                    PRIMARY KEY (user_a, user_b)
                )
            """);
        }
    }

    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                plugin.getLogger().info("Database connection closed.");
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Error closing database", e);
        }
    }

    private Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            initialize();
            if (connection == null) throw new SQLException("Database connection is unavailable.");
        }
        return connection;
    }

    // ---- Player Data ----

    public void ensurePlayer(UUID uuid, String username) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "MERGE INTO players (uuid, username, last_seen) KEY(uuid) VALUES (?, ?, NOW())")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, username);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to ensure player record for " + username, e);
        }

        try (PreparedStatement ps = getConnection().prepareStatement(
                "MERGE INTO stats (uuid) KEY(uuid) VALUES (?)")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to ensure stats record for " + username, e);
        }
    }

    public void updateLastSeen(UUID uuid) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET last_seen = NOW() WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to update last_seen for " + uuid, e);
        }
    }

    public UUID findPlayerUuidByName(String username) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT uuid FROM players WHERE LOWER(username) = LOWER(?) LIMIT 1")) {
            ps.setString(1, username);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return UUID.fromString(rs.getString("uuid"));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to lookup uuid by name: " + username, e);
        }
        return null;
    }

    public String findPlayerNameByUuid(UUID uuid) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT username FROM players WHERE uuid = ? LIMIT 1")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return rs.getString("username");
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to lookup username by uuid: " + uuid, e);
        }
        return null;
    }

    public Long getLastSeenMillis(UUID uuid) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT last_seen FROM players WHERE uuid = ? LIMIT 1")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                Timestamp ts = rs.getTimestamp("last_seen");
                if (ts != null) return ts.getTime();
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to load last_seen for " + uuid, e);
        }
        return null;
    }

    public boolean addFriend(UUID user1, UUID user2) {
        if (user1.equals(user2)) return false;
        String a = user1.toString();
        String b = user2.toString();
        if (a.compareTo(b) > 0) {
            String tmp = a;
            a = b;
            b = tmp;
        }
        try (PreparedStatement ps = getConnection().prepareStatement(
                "MERGE INTO friends (user_a, user_b) KEY(user_a, user_b) VALUES (?, ?)")) {
            ps.setString(1, a);
            ps.setString(2, b);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to add friend relation: " + user1 + " <-> " + user2, e);
            return false;
        }
    }

    public boolean removeFriend(UUID user1, UUID user2) {
        String a = user1.toString();
        String b = user2.toString();
        if (a.compareTo(b) > 0) {
            String tmp = a;
            a = b;
            b = tmp;
        }
        try (PreparedStatement ps = getConnection().prepareStatement(
                "DELETE FROM friends WHERE user_a = ? AND user_b = ?")) {
            ps.setString(1, a);
            ps.setString(2, b);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to remove friend relation: " + user1 + " <-> " + user2, e);
            return false;
        }
    }

    public boolean areFriends(UUID user1, UUID user2) {
        String a = user1.toString();
        String b = user2.toString();
        if (a.compareTo(b) > 0) {
            String tmp = a;
            a = b;
            b = tmp;
        }
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT 1 FROM friends WHERE user_a = ? AND user_b = ? LIMIT 1")) {
            ps.setString(1, a);
            ps.setString(2, b);
            ResultSet rs = ps.executeQuery();
            return rs.next();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to query friend relation: " + user1 + " <-> " + user2, e);
            return false;
        }
    }

    public java.util.List<UUID> getFriends(UUID user) {
        java.util.List<UUID> result = new java.util.ArrayList<>();
        String u = user.toString();
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT user_a, user_b FROM friends WHERE user_a = ? OR user_b = ?")) {
            ps.setString(1, u);
            ps.setString(2, u);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String a = rs.getString("user_a");
                String b = rs.getString("user_b");
                String other = a.equals(u) ? b : a;
                result.add(UUID.fromString(other));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to load friend list for " + user, e);
        }
        return result;
    }

    public PlayerData getPlayerData(UUID uuid) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT * FROM players WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return new PlayerData(
                    UUID.fromString(rs.getString("uuid")),
                    rs.getString("username"),
                    rs.getLong("xp"),
                    rs.getInt("level"),
                    rs.getString("chat_color"),
                    rs.getString("trail"),
                    rs.getString("chat_tag")
                );
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to load player data for " + uuid, e);
        }
        return null;
    }

    public void setXP(UUID uuid, long xp) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET xp = ? WHERE uuid = ?")) {
            ps.setLong(1, xp);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to set XP for " + uuid, e);
        }
    }

    public void setLevel(UUID uuid, int level) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET level = ? WHERE uuid = ?")) {
            ps.setInt(1, level);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to set level for " + uuid, e);
        }
    }

    public void setChatColor(UUID uuid, String color) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET chat_color = ? WHERE uuid = ?")) {
            ps.setString(1, color);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to set chat color for " + uuid, e);
        }
    }

    public void setTrail(UUID uuid, String trail) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET trail = ? WHERE uuid = ?")) {
            ps.setString(1, trail);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to set trail for " + uuid, e);
        }
    }

    public void setChatTag(UUID uuid, String tag) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE players SET chat_tag = ? WHERE uuid = ?")) {
            ps.setString(1, tag);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to set chat tag for " + uuid, e);
        }
    }

    public void addWin(UUID uuid, String gameType) {
        // Validate column name against whitelist — never concatenate user input into SQL
        String col = switch (gameType.toUpperCase()) {
            case "SPLEEF"       -> "spleef_wins";
            case "TNTRUN"       -> "tntrun_wins";
            case "HIDEANDSEEK"  -> "hideandseek_wins";
            default -> {
                plugin.getLogger().warning("Unknown game type for win recording: " + gameType);
                yield null;
            }
        };
        if (col == null) return;
        // games_played is already incremented by addGamePlayed in startGame — only increment wins here
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE stats SET games_won = games_won + 1, " + col + " = " + col + " + 1 WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to record win for " + uuid, e);
        }
    }

    public void addGamePlayed(UUID uuid) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "UPDATE stats SET games_played = games_played + 1 WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to increment games played for " + uuid, e);
        }
    }

    public record PlayerData(
        UUID uuid,
        String username,
        long xp,
        int level,
        String chatColor,
        String trail,
        String chatTag
    ) {}
}
