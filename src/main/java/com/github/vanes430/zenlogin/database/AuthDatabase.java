package com.github.vanes430.zenlogin.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public final class AuthDatabase {

    private final Path dbPath;
    private Connection connection;

    public AuthDatabase(Path dataDirectory) {
        this.dbPath = dataDirectory.resolve("accounts.db");
    }

    public synchronized void init() throws Exception {
        Files.createDirectories(dbPath.getParent());
        Class.forName("org.sqlite.JDBC");
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS accounts (
                    uuid TEXT PRIMARY KEY,
                    username TEXT NOT NULL,
                    password_hash TEXT NOT NULL,
                    is_premium INTEGER NOT NULL DEFAULT 0,
                    last_ip TEXT,
                    created_at INTEGER NOT NULL,
                    last_login INTEGER NOT NULL
                )
                """
            );
            st.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS meta (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )
                """
            );
        }
    }

    public synchronized Optional<String> getMeta(String key) {
        try (PreparedStatement ps = connection.prepareStatement("SELECT value FROM meta WHERE key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getString("value"));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return Optional.empty();
    }

    public synchronized void setMeta(String key, String value) {
        String sql = "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public synchronized Optional<String> getPasswordHash(UUID uuid) {
        String sql = "SELECT password_hash FROM accounts WHERE uuid = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getString("password_hash"));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return Optional.empty();
    }

    public synchronized boolean isPremium(UUID uuid) {
        String sql = "SELECT is_premium FROM accounts WHERE uuid = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("is_premium") == 1;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    public synchronized boolean setPremium(UUID uuid, boolean premium) {
        String sql = "UPDATE accounts SET is_premium = ? WHERE uuid = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, premium ? 1 : 0);
            ps.setString(2, uuid.toString());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public synchronized boolean isRegistered(UUID uuid) {
        return getPasswordHash(uuid).isPresent();
    }

    public synchronized boolean register(UUID uuid, String username, String passwordHash, String ip) {
        long now = Instant.now().getEpochSecond();
        String sql = "INSERT INTO accounts (uuid, username, password_hash, last_ip, created_at, last_login) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, username);
            ps.setString(3, passwordHash);
            ps.setString(4, ip);
            ps.setLong(5, now);
            ps.setLong(6, now);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public synchronized void updateLastLogin(UUID uuid, String ip) {
        String sql = "UPDATE accounts SET last_ip = ?, last_login = ? WHERE uuid = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, ip);
            ps.setLong(2, Instant.now().getEpochSecond());
            ps.setString(3, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public synchronized boolean updatePassword(UUID uuid, String newHash) {
        String sql = "UPDATE accounts SET password_hash = ? WHERE uuid = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, newHash);
            ps.setString(2, uuid.toString());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public record AccountInfo(String uuid, String username, boolean premium, String lastIp, long createdAt, long lastLogin) {}

    public synchronized Optional<AccountInfo> getAccountInfo(String username) {
        String sql = "SELECT uuid, username, is_premium, last_ip, created_at, last_login FROM accounts WHERE LOWER(username) = LOWER(?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new AccountInfo(
                        rs.getString("uuid"),
                        rs.getString("username"),
                        rs.getInt("is_premium") == 1,
                        rs.getString("last_ip"),
                        rs.getLong("created_at"),
                        rs.getLong("last_login")
                    ));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return Optional.empty();
    }

    public synchronized boolean deleteByUsername(String username) {
        String sql = "DELETE FROM accounts WHERE LOWER(username) = LOWER(?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
            connection = null;
        }
    }
}
